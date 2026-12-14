"""Onda — servidor de música personal."""
import logging
import threading
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request, Response
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from . import auth, db
from .config import APP_PASSWORD, AUDIO_FORMAT, CLIENT_DIR, MUSIC_DIR
from .downloader import manager
from .library import scan_library
from .routes import downloads, library, playlists, versions, spectrum

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
log = logging.getLogger("onda")


@asynccontextmanager
async def lifespan(_app: FastAPI):
    db.init_db()
    manager.start()
    # Al arrancar, un volumen temporalmente inaccesible nunca debe vaciar la biblioteca.
    threading.Thread(target=scan_library, kwargs={"prune": False}, name="scan", daemon=True).start()
    if not APP_PASSWORD:
        log.warning("ONDA_PASSWORD no está definida: cualquiera con acceso a la red puede usar el servidor.")
    log.info("Biblioteca en %s (formato %s)", MUSIC_DIR, AUDIO_FORMAT)
    yield


app = FastAPI(title="Onda", version="2.1.0", lifespan=lifespan, docs_url="/api/docs", openapi_url="/api/openapi.json")


class LoginIn(BaseModel):
    password: str


@app.post("/api/auth/login")
def login(body: LoginIn, request: Request, response: Response):
    if not auth.check_password(body.password):
        return JSONResponse({"detail": "Contraseña incorrecta"}, status_code=401)
    response.set_cookie(
        auth.COOKIE_NAME, auth.make_token(), max_age=auth.SESSION_DAYS * 86400, httponly=True,
        samesite="lax", secure=request.url.scheme == "https",
    )
    return {"ok": True, "app": "onda"}


@app.post("/api/auth/logout")
def logout(response: Response):
    response.delete_cookie(auth.COOKIE_NAME)
    return {"ok": True, "app": "onda"}


@app.get("/api/auth/me")
def me(request: Request):
    return {"authenticated": auth.check_token(request.cookies.get(auth.COOKIE_NAME)),
            "password_required": bool(APP_PASSWORD)}


@app.get("/api/health")
def health():
    return {"ok": True, "app": "onda"}


app.include_router(library.router)
app.include_router(playlists.router)
app.include_router(downloads.router)
app.include_router(versions.router)
app.include_router(spectrum.router)

# ---------------------------------------------------------------- cliente web
if CLIENT_DIR.is_dir():
    if (CLIENT_DIR / "assets").is_dir():
        app.mount("/assets", StaticFiles(directory=CLIENT_DIR / "assets"), name="assets")

    @app.get("/{path:path}", include_in_schema=False)
    def spa(path: str):
        if path.startswith("api/"):
            return JSONResponse({"detail": "No encontrado"}, status_code=404)
        candidate = (CLIENT_DIR / path).resolve()
        if path and candidate.is_file() and CLIENT_DIR in candidate.parents:
            headers = {"Cache-Control": "no-cache"} if candidate.name in ("sw.js", "manifest.webmanifest") else None
            return FileResponse(candidate, headers=headers)
        return FileResponse(CLIENT_DIR / "index.html", headers={"Cache-Control": "no-cache"})
else:
    @app.get("/", include_in_schema=False)
    def no_client():
        return JSONResponse({"detail": f"Cliente no compilado. Ejecuta 'npm run build' en client/ (se esperaba {CLIENT_DIR})."})


def run() -> None:
    import os

    import uvicorn

    uvicorn.run("app.main:app", host=os.environ.get("ONDA_HOST", "0.0.0.0"), port=int(os.environ.get("ONDA_PORT", "8800")),
                proxy_headers=True, forwarded_allow_ips="*")


if __name__ == "__main__":
    run()
