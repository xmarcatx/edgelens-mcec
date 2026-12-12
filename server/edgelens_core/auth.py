"""Request authentication shared by edge and cloud.

AUTH_MODE=off       -> trust the optional X-User-Id header (local development)
AUTH_MODE=firebase  -> verify the Firebase ID token sent by the app
                       (Authorization: Bearer <idToken>) with firebase-admin.

The edge node forwards observations later (store-and-forward), when the user's
ID token may have expired: edge -> cloud calls are therefore authenticated
with a shared secret (X-Edge-Key == EDGE_SHARED_KEY) and carry X-User-Id.
"""
from __future__ import annotations

import hmac
import os
from typing import Optional


class AuthError(Exception):
    pass


def _bearer(header: Optional[str]) -> Optional[str]:
    if header and header.lower().startswith("bearer "):
        return header[7:].strip() or None
    return None


def resolve_uid(authorization: Optional[str], user_header: Optional[str], mode: Optional[str] = None,
                edge_key: Optional[str] = None) -> str:
    mode = (mode or os.environ.get("AUTH_MODE", "off")).lower()
    shared = os.environ.get("EDGE_SHARED_KEY")
    if edge_key and shared and hmac.compare_digest(edge_key, shared):
        return user_header or "edge"
    if mode == "off":
        return user_header or "anonymous"
    token = _bearer(authorization)
    if not token:
        raise AuthError("missing bearer token")
    try:
        import firebase_admin
        from firebase_admin import auth as fb_auth

        if not firebase_admin._apps:
            firebase_admin.initialize_app()
        decoded = fb_auth.verify_id_token(token)
        return decoded["uid"]
    except AuthError:
        raise
    except Exception as exc:
        raise AuthError(f"invalid token: {exc}") from exc
