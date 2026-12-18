// Receive-only intercom denoiser. All state belongs to this call.
// Four overlapping Hann windows sum to 1.5 after analysis and synthesis.
const N = 1024, H = N / 4, K = N / 2;
const limits = [-32,-29,-26,-32], depths = [12,19,26];

class IntercomBands extends AudioWorkletProcessor {
    constructor(options) {
        super();
        this.level = options.processorOptions.level;
        this.port.onmessage = e => { if (depths[e.data]) this.level = e.data; };
        this.input = new Float32Array(N);
        this.output = new Float32Array(N);
        this.re = new Float32Array(N);
        this.im = new Float32Array(N);
        this.window = new Float32Array(N);
        this.reverse = new Uint16Array(N);
        this.cos = new Float32Array(K);
        this.sin = new Float32Array(K);
        this.power = new Float32Array(K+1);
        this.floor = new Float32Array(K+1);
        this.mask = new Float32Array(K+1);
        this.band = new Uint8Array(K+1);
        this.energy = new Float32Array(4);
        this.scale = new Float32Array(4).fill(1);
        this.pos = this.learned = 0;
        for (let i=0;i<N;i++) {
            const angle = 2*Math.PI*i/N;
            this.window[i] = 0.5-0.5*Math.cos(angle);
            this.reverse[i] = (this.reverse[i>>1]>>1) | ((i&1)*K);
            if (i<K) {
                this.cos[i] = Math.cos(angle);
                this.sin[i] = Math.sin(angle);
            }
            if (i<=K) {
                const f = sampleRate*i/N;
                this.band[i] = f<380 ? 0 : f<800 ? 1 : f<5000 ? 2 : 3;
            }
        }
    }

    fft(inverse) {
        const {re,im,reverse,cos,sin} = this;
        for (let i=0;i<N;i++) {
            const j=reverse[i];
            if (i>=j) continue;
            const r=re[i], v=im[i];
            re[i]=re[j]; im[i]=im[j]; re[j]=r; im[j]=v;
        }
        for (let half=1;half<N;half*=2) {
            const step=K/half;
            for (let start=0;start<N;start+=2*half) {
                for (let i=start,k=0;i<start+half;i++,k+=step) {
                    const j=i+half, c=cos[k], s=inverse ? sin[k] : -sin[k];
                    const r=c*re[j]-s*im[j], v=c*im[j]+s*re[j];
                    re[j]=re[i]-r; im[j]=im[i]-v;
                    re[i]+=r; im[i]+=v;
                }
            }
        }
    }

    frame() {
        const {re,im,window,input,output,power,floor,mask,band,energy,scale} = this;
        let rms2=0;
        for (let i=0;i<N;i++) {
            re[i]=input[i]*window[i];
            rms2+=input[i]*input[i]/N;
        }
        im.fill(0);
        this.fft(false);
        for (let i=0;i<=K;i++) power[i]=re[i]*re[i]+im[i]*im[i];

        // Learn from quiet intervals only. Silence, speech and impacts must not
        // replace the background. Cap each upward update to reject outliers.
        const learn = rms2>1e-9 && rms2<0.00005;
        const alpha = 1/Math.min(100,this.learned+1);
        const strength = depths[this.level]*Math.min(1,Math.max(0,this.learned-6)/36);
        energy.fill(0);
        for (let i=0;i<=K;i++) {
            const p=(2*power[i]+power[Math.max(0,i-1)]+power[Math.min(K,i+1)])/4;
            if (learn) {
                const estimate=this.learned<6 ? p : Math.min(p,5*floor[i]+1e-8);
                floor[i]+=alpha*(estimate-floor[i]);
            }
            const snr=10*Math.log10((p+1e-12)/(floor[i]+1e-12));
            const speech=Math.min(1,Math.max(0,(snr-2)/9));
            mask[i]=10**(-strength*(1-speech)/20);
            energy[band[i]]+=power[i]*mask[i]*mask[i];
        }
        if (learn) this.learned=Math.min(100,this.learned+1);
        // Fast independent limiters keep a low-frequency impact from ducking consonants.
        for (let b=0;b<4;b++) {
            const db=10*Math.log10(energy[b]*2/(N*N*0.375)+1e-12);
            const over=Math.max(0,db-limits[b]-(2-this.level)*3);
            const target=10**(-0.92*over/20);
            scale[b]=Math.min(target,scale[b]+0.12*(target-scale[b]));
        }
        for (let i=0;i<=K;i++) {
            const g=mask[i]*scale[band[i]];
            re[i]*=g; im[i]*=g;
            if (i>0 && i<K) { re[N-i]=re[i]; im[N-i]=-im[i]; }
        }
        this.fft(true);
        output.copyWithin(0,H);
        output.fill(0,N-H);
        for (let i=0;i<N;i++) output[i]+=re[i]*window[i]/(1.5*N);
        input.copyWithin(0,H);
    }

    process(inputs,outputs) {
        const src=inputs[0][0], dst=outputs[0][0];
        for (let i=0;i<dst.length;i++) {
            dst[i]=this.output[this.pos];
            this.input[N-H+this.pos]=src ? src[i] : 0;
            if (++this.pos===H) {
                this.frame();
                this.pos=0;
            }
        }
        return true;
    }
}
registerProcessor("intercom-bands",IntercomBands);
