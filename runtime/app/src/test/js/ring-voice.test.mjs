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

function detector(rate) {
    const fftSize = rate > 56000 ? 32768 : 16384;
    let peaks = [];
    const analyser = {fftSize,frequencyBinCount:fftSize/2,getFloatFrequencyData(bins) {
        bins.fill(-85);
        for (const hz of peaks) {
            const k = hz*fftSize/rate;
            for (let i=Math.round(k)-2;i<=Math.round(k)+2;i++)
                bins[i] = Math.max(bins[i],-35-5*(i-k)**2);
        }
    }};
    const param = () => ({value:0,setTargetAtTime(db){this.value=db;}});
    const filters = Array.from({length:6},()=>({frequency:param(),gain:param(),Q:param()}));
    const clock = {sampleRate:rate,currentTime:0};
    const tick = tracker(analyser,filters,clock);
    return {
        advance(tones,n) {
            peaks=tones;
            for(let i=0;i<n;i++) {clock.currentTime+=0.25;tick();}
        },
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
