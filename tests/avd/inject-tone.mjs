// Feed PCM from a calibrated tone or a WAV fixture into the emulator microphone.
import { once } from 'node:events';
import { readFile } from 'node:fs/promises';
import { connect } from 'node:http2';
import { setTimeout } from 'node:timers/promises';

const [discoveryFile, source = '4', wavFile] = process.argv.slice(2);
const seconds = Number(source);
if (!discoveryFile || (source === '--wav'
    ? !wavFile : !Number.isInteger(seconds) || seconds < 1 || seconds > 30)) {
    throw new Error('Usage: node tests/avd/inject-tone.mjs <emulator-discovery.ini> [1-30 seconds | --wav <wav>]');
}
const discovery = await readFile(discoveryFile, 'utf8');
const token = discovery.match(/^grpc\.token=(.+)$/m)?.[1].trim();
const port = discovery.match(/^grpc\.port=(\d+)\s*$/m)?.[1];
if (!token || !port) {
    throw new Error('Expected a discovery file for -grpc-use-token');
}

const sampleRate = 48_000;
const frameMs = 20;
const pcm = Buffer.alloc(sampleRate * frameMs / 1000 * 2);
const wav = wavFile ? readPcm16(await readFile(wavFile)) : null;
const frameCount = wav ? Math.ceil(wav.samples * 1000 / wav.rate / frameMs)
    : seconds * 1000 / frameMs;
if (!wav) {
    for (let i = 0; i < pcm.length / 2; i++) {
        pcm.writeInt16LE(Math.round(8192 * Math.sin(2 * Math.PI * 500 * i / sampleRate)), 2 * i);
    }
}

function readPcm16(wave) {
    if (wave.toString('ascii', 0, 4) !== 'RIFF' || wave.toString('ascii', 8, 12) !== 'WAVE') {
        throw new Error('Expected RIFF/WAVE');
    }
    let format;
    let data;
    for (let offset = 12; offset + 8 <= wave.length;) {
        const name = wave.toString('ascii', offset, offset + 4);
        const size = wave.readUInt32LE(offset + 4);
        const start = offset + 8;
        if (start + size > wave.length) {
            throw new Error('Truncated WAV chunk');
        }
        if (name === 'fmt ') format = wave.subarray(start, start + size);
        if (name === 'data') data = wave.subarray(start, start + size);
        offset = start + size + (size % 2);
    }
    if (!format || format.length < 16 || !data?.length) {
        throw new Error('Expected format and audio in WAV');
    }
    const encoding = format.readUInt16LE(0);
    const pcmGuid = Buffer.from('0100000000001000800000aa00389b71', 'hex');
    const isPcm = encoding === 1 || (encoding === 0xfffe && format.length >= 40
        && format.subarray(24, 40).equals(pcmGuid));
    const channels = format.readUInt16LE(2);
    const rate = format.readUInt32LE(4);
    const sampleBytes = channels * 2;
    if (!isPcm || format.readUInt16LE(14) !== 16 || (channels !== 1 && channels !== 2)
        || rate < 8_000 || rate > 48_000 || format.readUInt16LE(12) !== sampleBytes
        || data.length % sampleBytes) {
        throw new Error('Expected mono or stereo PCM16 WAV at 8–48 kHz');
    }
    return { data, channels, rate, samples: data.length / sampleBytes };
}

function monoSample(wave, sample) {
    if (sample >= wave.samples) return 0;
    const offset = sample * wave.channels * 2;
    const left = wave.data.readInt16LE(offset);
    return wave.channels === 1 ? left : (left + wave.data.readInt16LE(offset + 2)) / 2;
}

// Encode the two protobuf messages defined in the emulator SDK's emulator_controller.proto.
function varint(value) {
    const bytes = [];
    while (value >= 128) {
        bytes.push((value & 127) | 128);
        value >>>= 7;
    }
    bytes.push(value);
    return bytes;
}

const format = [0x08, ...varint(sampleRate), 0x18, 1, 0x20, 0]; // Mono, S16, buffered.
const packetHeader = [0x0a, ...varint(format.length), ...format, 0x1a, ...varint(pcm.length)];
const packet = Buffer.concat([Buffer.from(packetHeader), pcm]);
// Each gRPC message starts with a compression flag (zero) and a big-endian length.
const prefix = Buffer.alloc(5);
prefix.writeUInt32BE(packet.length, 1);
const toneFrame = Buffer.concat([prefix, packet]);
const client = connect(`http://127.0.0.1:${port}`);
const call = client.request({
    ':method': 'POST',
    ':path': '/android.emulation.control.EmulatorController/injectAudio',
    'content-type': 'application/grpc',
    'authorization': `Bearer ${token}`,
    'te': 'trailers',
});
let status;
let message;
for (const event of ['response', 'trailers']) {
    call.on(event, (headers) => {
        status = headers['grpc-status'] ?? status;
        message = headers['grpc-message'] ?? message;
    });
}
const completed = new Promise((resolve, reject) => {
    call.once('end', resolve);
    call.once('error', reject);
});
call.resume();
try {
    await Promise.all([completed, sendFrames()]);
    if (status !== '0') {
        throw new Error(`gRPC ${status}: ${message ?? ''}`);
    }
    console.log('Emulator gRPC accepted ' + (wav ? wavFile : 'the 500 Hz PCM stream'));
} finally {
    client.close();
}

async function sendFrames() {
    for (let i = 0; i < frameCount && !call.closed; i++) {
        if (wav) {
            // Resample the fixture or host recording to the 48 kHz emulator input.
            const samples = pcm.length / 2;
            for (let j = 0; j < samples; j++) {
                const offset = (i * samples + j) * wav.rate / sampleRate;
                const index = Math.floor(offset);
                const a = monoSample(wav, index);
                const b = monoSample(wav, index + 1);
                pcm.writeInt16LE(Math.round(a + (b - a) * (offset - index)), j * 2);
            }
            // Buffered mode is paced by the emulator. Avoid host timer jitter between WAV frames.
            if (!call.write(Buffer.concat([prefix, Buffer.from(packetHeader), pcm]))) {
                await Promise.race([once(call, 'drain'), completed]);
            }
        } else {
            call.write(toneFrame);
            await setTimeout(frameMs);
        }
    }
    call.end();
}
