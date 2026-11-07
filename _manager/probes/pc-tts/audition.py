"""CPU-only, network-disabled audition of fixed local models and inputs."""
import argparse
import copy
import hashlib
import importlib.metadata
import json
import os
from pathlib import Path
import socket
import tempfile
import time

ROOT = Path(__file__).resolve().parents[3]
LOCAL = ROOT / '_manager/local/pc-tts-audition'
(LOCAL / 'tmp').mkdir(parents=True, exist_ok=True)
tempfile.tempdir = str(LOCAL / 'tmp')
os.environ['HF_HOME'] = str(LOCAL / 'hf-cache')
os.environ['HF_HUB_OFFLINE'] = '1'
os.environ['HF_HUB_DISABLE_IMPLICIT_TOKEN'] = '1'
os.environ['TRANSFORMERS_OFFLINE'] = '1'

def deny_network(*args, **kwargs):
    raise RuntimeError('Network is disabled during local audio synthesis.')

socket.socket.connect = deny_network
socket.create_connection = deny_network

def sha256(path):
    with path.open('rb') as handle:
        return hashlib.file_digest(handle, 'sha256').hexdigest()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('engine', choices=['kokoro', 'pocket'])
    parser.add_argument('--run', default='2026-11-07-audition001')
    parser.add_argument('--threads', type=int, default=2)
    args = parser.parse_args()
    if not args.run.replace('-', '').isalnum():
        raise ValueError('Invalid run folder name')
    output = ROOT / '_manager/artifacts/pc-tts' / args.run / args.engine
    output.mkdir(parents=True, exist_ok=True)
    if list(output.glob('*.wav')):
        raise RuntimeError('Existing audio is preserved; choose a new run name.')
    print(json.dumps({'event': 'initializing_runtime', 'engine': args.engine}), flush=True)
    import numpy as np
    import soundfile as sf
    import torch
    torch.set_num_threads(args.threads)
    torch.set_num_interop_threads(1)
    torch.manual_seed(42)
    source_dir = LOCAL / 'models' / args.engine
    sources = json.loads((source_dir / 'sources.json').read_text())
    # Bind execution to the downloaded artifact manifest, never to mutable main.
    for source in sources:
        if sha256(source_dir / source['file']) != source['sha256']:
            raise RuntimeError('Model source hash mismatch')
    started = time.perf_counter()
    if args.engine == 'kokoro':
        import espeakng_loader
        from phonemizer.backend.espeak.wrapper import EspeakWrapper
        EspeakWrapper.set_library(espeakng_loader.get_library_path())
        EspeakWrapper.set_data_path(espeakng_loader.get_data_path())
        from kokoro import KModel, KPipeline
        model = KModel(repo_id='hexgrad/Kokoro-82M', config=str(source_dir / 'config.json'),
                       model=str(source_dir / 'model.pth')).to('cpu').eval()
        pipeline = KPipeline(lang_code='a', repo_id='hexgrad/Kokoro-82M', model=model, device='cpu')
        if pipeline.g2p.fallback is None:
            raise RuntimeError('Missing pronunciation fallback; refusing silently skipped words.')
        voice = torch.load(source_dir / 'af_heart.pt', map_location='cpu', weights_only=True)
        sample_rate = 24000
        voice_name = 'af_heart'
        def synthesize(text):
            result = list(pipeline(text, voice=voice, speed=1.0, split_pattern=r'\n+'))
            if not result or any(part.audio is None for part in result):
                raise RuntimeError('Incomplete Kokoro output')
            return np.concatenate([part.audio.detach().cpu().numpy() for part in result]), len(result)
    else:
        import pocket_tts
        import yaml
        from pocket_tts import TTSModel
        upstream_config = Path(pocket_tts.__file__).parent / 'config/english.yaml'
        config = yaml.safe_load(upstream_config.read_text(encoding='utf-8'))
        config['weights_path'] = str(source_dir / 'model.safetensors')
        config['weights_path_without_voice_cloning'] = None
        config['flow_lm']['lookup_table']['tokenizer_path'] = str(source_dir / 'tokenizer.json')
        local_config = source_dir / 'english-local.yaml'
        local_config.write_text(yaml.safe_dump(config), encoding='utf-8')
        model = TTSModel.load_model(config=local_config)
        # Official no-cloning weights plus their matching precomputed voice embedding.
        model.has_voice_cloning = False
        voice = model.get_state_for_audio_prompt(source_dir / 'alba.safetensors')
        voice_name = 'alba'
        sample_rate = model.sample_rate
        def synthesize(text):
            audio = model.generate_audio(copy.deepcopy(voice), text)
            return audio.detach().cpu().numpy(), None
    load_seconds = time.perf_counter() - started
    samples = json.loads((LOCAL / 'samples.json').read_text(encoding='utf-8'))
    metadata = {'engine': args.engine, 'package_version': importlib.metadata.version('kokoro' if args.engine == 'kokoro' else 'pocket-tts'),
                'torch_version': torch.__version__, 'device': 'cpu', 'threads': torch.get_num_threads(),
                'seed': 42, 'voice': voice_name, 'sample_rate': sample_rate, 'offline_network_blocked': True,
                'load_seconds': round(load_seconds, 3), 'sources': sources,
                'auditory_acceptance': 'pending_user_listening', 'results': []}
    print(json.dumps({'event': 'loaded', 'engine': args.engine, 'seconds': round(load_seconds, 3)}), flush=True)
    combined = []
    for index, sample in enumerate(samples):
        print(json.dumps({'event': 'generating', 'engine': args.engine, 'sample': sample['id']}), flush=True)
        torch.manual_seed(42 + index)
        started = time.perf_counter()
        # Pocket creates a generation thread; inference tensors cannot be mutated
        # there. Its official API uses no_grad, which preserves normal KV caches.
        context = torch.inference_mode() if args.engine == 'kokoro' else torch.no_grad()
        with context:
            audio, chunks = synthesize(sample['text'])
        elapsed = time.perf_counter() - started
        audio = np.asarray(audio, dtype=np.float32).reshape(-1)
        if not audio.size or not np.isfinite(audio).all():
            raise RuntimeError('Empty or nonfinite audio')
        peak = float(np.abs(audio).max())
        rms = float(np.sqrt(np.mean(audio ** 2)))
        if peak < 1e-4 or rms < 1e-5:
            raise RuntimeError('Near-silent audio')
        path = output / (sample['id'] + '.wav')
        sf.write(str(path), audio, sample_rate, subtype='PCM_16')
        seconds = audio.size / sample_rate
        result = {'id': sample['id'], 'label': sample['label'], 'input_sha256': sample['sha256'],
                  'words': sample['words'], 'generation_seconds': round(elapsed, 3),
                  'audio_seconds': round(seconds, 3), 'real_time_factor': round(elapsed / seconds, 3),
                  'first_generation_after_load': index == 0, 'chunks': chunks, 'peak': round(peak, 6),
                  'rms': round(rms, 6), 'clipped_fraction': float(np.mean(np.abs(audio) >= 1)),
                  'file': path.name, 'bytes': path.stat().st_size, 'sha256': sha256(path)}
        metadata['results'].append(result)
        (output / 'RESULT.json').write_text(json.dumps(metadata, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps(result, ensure_ascii=True), flush=True)
        if combined:
            combined.append(np.zeros(sample_rate, dtype=np.float32))
        combined.append(audio)
    sf.write(str(output / 'all-three.wav'), np.concatenate(combined), sample_rate, subtype='PCM_16')
    (output / 'inputs.json').write_text(json.dumps(samples, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'event': 'completed', 'output': str(output)}), flush=True)

if __name__ == '__main__':
    main()
