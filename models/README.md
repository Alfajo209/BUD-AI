# models/

Model weights are **never committed to Git**. They live in Google Drive (training) and are copied to
the phone or server when deployed. Only small text manifests are tracked here.

| Folder | Contents | In Git? |
|---|---|---|
| `checkpoints/` | Training checkpoints | No |
| `adapters/` | LoRA / QLoRA adapters | No |
| `exported/` | Quantised models (e.g. GGUF) ready for the phone or server | No |
| `manifests/` | One JSON per released model: name, base model, licence, dataset version, quantisation, SHA-256, evaluation scores | Yes |
