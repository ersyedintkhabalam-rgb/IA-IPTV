# IA TV Owner Media Server

This adds a private owner upload API and a browser-based Owner Studio. It is a starter deployment, not a production-certified OTT service.

## Run locally
1. Install Python 3.11+.
2. `python -m venv .venv` and activate it.
3. `pip install -r requirements.txt`
4. Set a long random `IA_TV_ADMIN_TOKEN`.
5. Set `IA_TV_DATA_DIR` to a persistent folder with sufficient disk space.
6. Run `uvicorn main:app --host 0.0.0.0 --port 8080`.
7. Open `admin.html` in a browser, enter the HTTPS server URL and admin token.

## Before public use
Deploy behind HTTPS, use persistent object storage (S3-compatible) rather than an ephemeral container disk, configure a CDN and byte-range streaming, add rate limits, audit logs, backups, malware scanning, and secure owner authentication. The simple file response here is for initial testing only. The admin token must remain private.

Only upload and distribute videos for which IA TV has streaming and download rights. The Android app is not yet wired to this API; its catalogue integration and Google OAuth client configuration are separate required steps.
