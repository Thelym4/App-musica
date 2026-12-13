"""Autenticación sencilla de un solo usuario mediante cookie firmada."""
import hashlib
import hmac
import time

from fastapi import HTTPException, Request

from .config import APP_PASSWORD, SECRET_KEY

COOKIE_NAME = "onda_session"
SESSION_DAYS = 180


def _sign(payload: str) -> str:
    return hmac.new(SECRET_KEY.encode(), payload.encode(), hashlib.sha256).hexdigest()


def make_token() -> str:
    expires = int(time.time()) + SESSION_DAYS * 86400
    # El hash de la contraseña forma parte de la firma: cambiarla invalida las sesiones.
    payload = f"{expires}"
    return f"{payload}.{_sign(payload + APP_PASSWORD)}"


def check_token(token: str | None) -> bool:
    if not APP_PASSWORD:
        return True
    if not token or "." not in token:
        return False
    payload, sig = token.rsplit(".", 1)
    if not hmac.compare_digest(sig, _sign(payload + APP_PASSWORD)):
        return False
    try:
        return int(payload) > time.time()
    except ValueError:
        return False


def check_password(password: str) -> bool:
    if not APP_PASSWORD:
        return True
    return hmac.compare_digest(password.encode(), APP_PASSWORD.encode())


def require_auth(request: Request) -> None:
    if not check_token(request.cookies.get(COOKIE_NAME)):
        raise HTTPException(status_code=401, detail="No autenticado")
