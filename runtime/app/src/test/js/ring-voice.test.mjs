import {readFileSync} from "node:fs";
import assert from "node:assert/strict";
import {runInNewContext} from "node:vm";
import test from "node:test";

const page = readFileSync(new URL("../../main/assets/ring.html",import.meta.url),"utf8");
const tracker = runInNewContext(page.slice(page.indexOf("function humTracker"),page.indexOf("function incomingAudio"))+"\nhumTracker");
for (const rate of [44100,48000,96000]) {
    test("Detect stable off-grid frequencies and release them at "+rate, () => {
        const {advance,active} = detector(rate);
        const tones = [50,60,137.4,923.7,3581.3,7255.9];
        advance(tones,6);
        assert.equal(active().length,0);
        advance(tones,4);
        const actual = active();
        assert.equal(actual.length,tones.length);
        tones.forEach((f,i)=>assert.ok(Math.abs(actual[i]-f)<0.1));
        advance([],2);
        assert.equal(active().length,6);
        advance([],3);
        assert.equal(active().length,0);
        advance([73.2,470.4],10);
        assert.equal(active().length,2);
    });
}

function detector(rate, profile, measure) {
    const fftSize = rate > 56000 ? 32768 : 16384;
    let peaks = [], levels = [];
    const analyser = {fftSize,frequencyBinCount:fftSize/2,getFloatFrequencyData(bins) {
        bins.fill(levels.length ? -96 : -85);
        for (const hz of peaks) {
            const k = hz*fftSize/rate;
            for (let i=Math.round(k)-2;i<=Math.round(k)+2;i++)
                bins[i] = Math.max(bins[i],(levels[peaks.indexOf(hz)] ?? -35)-5*(i-k)**2);
        }
    }};
    const param = () => ({value:0,setTargetAtTime(db){this.value=db;}});
    const filters = Array.from({length:6},()=>({frequency:param(),gain:param(),Q:param()}));
    const clock = {sampleRate:rate,currentTime:0};
    const tick = tracker(analyser,filters,clock,profile,measure);
    return {
        advance(tones,n,db=[]) {
            levels=db;
            peaks=tones;
            for(let i=0;i<n;i++) {clock.currentTime+=0.25;tick();}
        },
        depth:()=>filters.map(f=>f.gain.value).filter(db=>db<0),
        active:()=>filters.filter(f=>f.gain.value<0).map(f=>f.frequency.value).sort((a,b)=>a-b)
    };
}

test("Leave vowel harmonics, pitch movement, noise and brief tones alone", () => {
    const {advance,active} = detector(48000);
    advance([151,302,453,604,755,906],16);
    assert.deepEqual(active(),[]);
    advance([302,453,604,755,906],16);
    assert.deepEqual(active(),[]);
    advance([],6);
    for(let i=0;i<12;i++) advance([130+i*1.6],1);
    advance([643],3);
    advance(Array.from({length:400},(_,i)=>50+i),12);
    assert.deepEqual(active(),[]);
    advance([151,302,453,604,755,906,1327.5],10);
    assert.equal(active().length,1);
    assert.ok(Math.abs(active()[0]-1327.5)<0.1);
});

test("Unavailable audio engine keeps the original track and leaves the microphone alone", () => {
    const signals = [];
    const audio = {muted:true,play:async()=>{}};
    const track = {kind:"audio"};
    const receive = runInNewContext(page.slice(page.indexOf("let enhanceVoice"),page.indexOf("pc.ontrack ="))+"\nincomingAudio", {
        audio, MediaStream:class {constructor(tracks){this.tracks=tracks;}},
        AudioContext:class {constructor(){throw new Error("Audio unavailable");}},
        clearInterval,clearTimeout,send:type=>signals.push(type),failed:()=>assert.fail()
    });
    const output = receive(track);
    assert.equal(audio.srcObject.tracks[0],track);
    assert.equal(audio.muted,false);
    assert.deepEqual(signals,["plain"]);
    output.close();
});

const windowFor = runInNewContext(page.slice(page.indexOf("function calibrationWindow"),page.indexOf("function humTracker"))+"\ncalibrationWindow");
test("Five second measurement keeps only stable unvoiced peaks",()=>{
    const reports=[];
    const measure = windowFor((type,data)=>reports.push([type,data]));
    const {advance} = detector(48000,undefined,measure);
    advance([137.4,923.7,210,420,630,840,1120],6);
    advance([137.4,923.7,210,420,630,840],14);
    assert.deepEqual(reports.map(r=>r[1]),[5,4,3,2,1]);
    advance([137.4,923.7],5);
    assert.equal(reports.length,6);
    assert.equal(reports[5][0],"measured");
    assert.deepEqual(Array.from(reports[5][1]).sort((a,b)=>a-b),[137.4,923.7]);
});
test("Silence yields no new calibration",()=>{
    let result;
    const measure = windowFor((type,data)=>{if(type==="measured")result=data;});
    detector(48000,undefined,measure).advance([],21);
    assert.equal(result.length,0);
});
test("Stored tone requires a match and responds to strength during preview",()=>{
    const profile={level:0,hz:[137.4]};
    const {advance,depth}=detector(48000,profile);
    advance([],4);
    assert.deepEqual(depth(),[]);
    advance([137.6,611],3);
    assert.deepEqual(depth(),[-12]);
    profile.level=1;
    advance([137.6],1);
    assert.deepEqual(depth(),[-20]);
    profile.level=2;
    advance([137.6],1);
    assert.deepEqual(depth(),[-28]);
    advance([],6);
    assert.deepEqual(depth(),[]);
});

test("Only connected, unmuted input fills a five-second mono sample and cancellation discards it", () => {
    const pc = {connectionState:"connecting"}, track = {muted:true}, messages = [];
    let processor;
    const record = runInNewContext(page.slice(page.indexOf("function recordOriginal"),page.indexOf("pc.ontrack ="))+"\nrecordOriginal", {
        pc,btoa,audio:{play:()=>Promise.resolve()},failed:assert.fail,send:(type,data)=>messages.push([type,data]),
        MediaStream:class {constructor(tracks){ assert.equal(tracks[0],track); }},
        AudioContext:class {
            constructor(options){assert.equal(options.sampleRate,48000);}
            createMediaStreamSource(){return {connect(){},disconnect(){}};}
            createScriptProcessor(){return processor = {connect(){},disconnect(){}};}
            resume(){return Promise.resolve();}
            close(){}
        }
    });
    const feed = () => processor.onaudioprocess({inputBuffer:{getChannelData:()=>new Float32Array(4096).fill(-0.5)}});
    const first = record(track);
    feed();
    pc.connectionState = "connected";
    feed();
    assert.equal(messages.length,0);
    track.muted = false;
    feed();
    first.close();
    assert.equal(processor.onaudioprocess,null);
    assert.deepEqual(messages.splice(0),[["countdown",5]]);
    record(track);
    for(let i=0;i<59;i++) feed();
    assert.deepEqual(messages.slice(0,5).map(m=>m[1]),[5,4,3,2,1]);
    assert.equal(messages[5][0],"sample");
    const bytes = Buffer.from(messages[5][1],"base64");
    assert.equal(bytes.length,480000);
    assert.equal(bytes.readInt16LE(479998),-16384);
    assert.equal(processor.onaudioprocess,null);
});

test("Quiet odd mains harmonics survive a short interruption, then release", () => {
    for (const base of [50,60]) {
        const {advance,active} = detector(48000);
        const tones = [5,7,19,21,23,47].map(n=>n*base);
        advance(tones,4,[-67,-76,-80,-72,-77,-79]);
        assert.equal(active().length,6);
        advance([],3);
        assert.equal(active().length,6);
        advance([],1);
        assert.deepEqual(active(),[]);
        advance([150,300,450,600,750,900,1050],14);
        assert.deepEqual(active(),[]);
    }
});

const quietGain = runInNewContext(page.slice(page.indexOf("function quietGain"),page.indexOf("function incomingAudio"))+"\nquietGain");
test("Residual attenuation requires hum, follows strength and releases immediately for speech",()=>{
    for (const level of [0,1,2]) {
        const gain = quietGain();
        for (let i=0;i<100;i++) assert.equal(gain(-54,i/60,false,level),1);
        assert.ok(Math.abs(gain(-54,2,true,level)-10**(-[4,9,14][level]/20))<1e-6);
        assert.equal(gain(-42,2.1,true,level),1);
        assert.equal(gain(-54,2.2,true,level),1);
        assert.equal(gain(-54,2.4,false,level),1);
    }
});

const bandsCode = readFileSync(new URL("../../main/assets/ring-bands.js",import.meta.url),"utf8");
function bandProcessor(sampleRate,level) {
    let Processor;
    runInNewContext(bandsCode,{
        sampleRate,
        AudioWorkletProcessor:class {constructor(){this.port={};}},
        registerProcessor(name,impl){assert.equal(name,"intercom-bands");Processor=impl;}
    });
    const instance=new Processor({processorOptions:{level}});
    return {instance,run(input) {
        const output=new Float32Array(input.length);
        for(let i=0;i<input.length;i+=128)
            instance.process([[input.subarray(i,i+128)]],[[output.subarray(i,i+128)]]);
        assert.ok(output.every(Number.isFinite));
        return output;
    }};
}

test("Band filter reconstructs quiet transients and stays silent with no input",()=>{
    for(const rate of [44100,48000,96000]) {
        const {instance,run}=bandProcessor(rate,2);
        const block=new Float32Array(128);
        instance.process([[]],[[block]]);
        assert.ok(block.every(v=>v===0));
        const impulse=new Float32Array(4096);
        impulse[10]=0.1;
        const output=run(impulse);
        assert.ok(Math.abs(output[1034]-0.1)<1e-6);
        output[1034]=0;
        assert.ok(output.every(v=>Math.abs(v)<1e-6));
    }
});

test("Intercom learns steady noise, changes depth live and limits bass separately from speech",()=>{
    const {instance,run}=bandProcessor(48000,0);
    const tone=(hz,amp)=>Float32Array.from({length:24576},(_,i)=>amp*Math.sin(i*2*Math.PI*hz/48000));
    const rms=a=>Math.sqrt(a.reduce((n,x)=>n+x*x,0)/a.length);
    const hum=tone(250,0.005);
    const soft=rms(run(hum).slice(-4096));
    instance.port.onmessage({data:2});
    const strong=rms(run(hum).slice(-4096));
    assert.ok(strong<soft*0.3);
    const bass=tone(188,0.5), speech=tone(1500,0.04);
    const mixed=run(bass.map((x,i)=>x+speech[i])).slice(-8192);
    const magnitude=hz=>2*Math.hypot(...[Math.sin,Math.cos].map(fn=>
        mixed.reduce((sum,v,i)=>sum+v*fn(2*Math.PI*hz*i/48000),0)))/mixed.length;
    assert.ok(magnitude(188)<0.1);
    assert.ok(magnitude(1500)>0.03);
});
