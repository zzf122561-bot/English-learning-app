# saber Studio distribution notices

This file is included in `licenses/` in the frozen distribution. The build also retains the installed distributions' `.dist-info` metadata, including their accompanying license and notice files. Keep the complete onedir directory when moving the application.

The bundled Kokoro model resources are the previously approved fixed artifacts from `hexgrad/Kokoro-82M`, revision `f3ff3571791e39611d31c381e3a41a3af07b4987`: config, model weights, `af_heart` voice, source/hash manifest, and the original model card. They are placed in `models/kokoro/` under the PyInstaller resource directory. The original model card declares Apache-2.0 and contains the upstream source and attribution information. Preserve the original card and manifest with the model. The Kokoro distribution's Apache license text is retained in its package metadata/licenses.

- Model source and attribution: [Kokoro model repository](https://huggingface.co/hexgrad/Kokoro-82M/tree/f3ff3571791e39611d31c381e3a41a3af07b4987).
- Engine code: [hexgrad/kokoro](https://github.com/hexgrad/kokoro).
- Dependency versions: `requirements.lock` in the source delivery; the frozen build retains installed package metadata and license materials.

The external English story Skill and the user's unique vocabulary database are not bundled. User DOCX files, generated audio, SQLite databases, caches and test evidence are not bundled.
