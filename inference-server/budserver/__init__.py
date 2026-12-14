"""BUD self-hosted inference server (Phase 8).

Runs BUD's own model on hardware the owner controls and turns a request into ONE structured tool request.
The server never executes anything: the phone validates the request again and runs it through its own
permission and confirmation layer.
"""

__version__ = "0.8.0"
