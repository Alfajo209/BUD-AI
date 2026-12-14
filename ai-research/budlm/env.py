"""Hardware inspection. The spec says: inspect the actual GPU before choosing a model size.

    python -m budlm.env           # prints the device report and the recommended config
"""
from __future__ import annotations

import json
import os
import shutil

import torch


def device_report(device: str | None = None) -> dict:
    device = device or ("cuda" if torch.cuda.is_available() else "cpu")
    rep: dict = {"device": device, "cpu_threads": torch.get_num_threads(), "cpu_count": os.cpu_count()}
    if device.startswith("cuda") and torch.cuda.is_available():
        p = torch.cuda.get_device_properties(0)
        rep.update({
            "gpu": p.name,
            "gpu_mem_gb": round(p.total_memory / 1e9, 1),
            "compute_capability": f"{p.major}.{p.minor}",
            "bf16": torch.cuda.is_bf16_supported(),
        })
    total, used, free = shutil.disk_usage(".")
    rep["disk_free_gb"] = round(free / 1e9, 1)
    return rep


def recommend_config(report: dict) -> str:
    """Config file name (in configs/) that fits this machine."""
    mem = report.get("gpu_mem_gb", 0)
    if mem >= 35:
        return "base-100m.json"  # A100 40/80 GB
    if mem >= 14:
        return "small-25m.json"  # T4 / L4 (16-24 GB); base-100m also fits but is slow on a T4
    if mem > 0:
        return "tiny-10m.json"
    return "tiny-cpu.json"


if __name__ == "__main__":
    r = device_report()
    print(json.dumps(r, indent=2))
    print("recommended config:", recommend_config(r))
