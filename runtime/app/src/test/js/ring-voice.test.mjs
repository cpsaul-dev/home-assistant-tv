import {readFileSync} from "node:fs";
import assert from "node:assert/strict";
import {runInNewContext} from "node:vm";
import test from "node:test";

const page = readFileSync(new URL("../../main/assets/ring.html",import.meta.url),"utf8");
const tracker = runInNewContext(page.slice(page.indexOf("function humTracker"),page.indexOf("function incomingAudio"))+"\nhumTracker");
for (const rate of [44100,48000,96000]) {
    test("Narrow tones, speech transients and release at "+rate, () => {
        const fftSize = rate > 56000 ? 32768 : 16384;
        let peaks = [];
        const analyser = {fftSize,frequencyBinCount:fftSize/2,getFloatFrequencyData(bins) {
            bins.fill(-85);
            for (const hz of peaks) bins[Math.round(hz*fftSize/rate)] = -35;
        }};
        const gains = new Map();
        const filters = [50,60,100,120,150,180,200,240,250,300,360].map(hz=>({
            frequency:{value:hz},gain:{setTargetAtTime(db){gains.set(hz,db);}}
        }));
        const tick = tracker(analyser,filters,{sampleRate:rate,currentTime:1});
        const advance = n => {for(let i=0;i<n;i++) tick();};
        peaks = [100,150];
        advance(3);
        peaks = [];
        advance(6);
        assert.equal(gains.size,0);
        peaks = [50,100,150,180,60,120];
        advance(8);
        assert.deepEqual([...gains.keys()].sort((a,b)=>a-b), [50,60,100,120,150,180]);
        peaks = [];
        advance(2);
        assert.equal(gains.get(100),-22);
        advance(6);
        for (const gain of gains.values()) assert.equal(gain,0);
        gains.clear();
        peaks = Array.from({length:400},(_,i)=>i);
        advance(10);
        assert.equal(gains.size,0);
    });
}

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
