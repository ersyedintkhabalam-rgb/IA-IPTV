import os, sqlite3, secrets, mimetypes
from pathlib import Path
from fastapi import FastAPI, UploadFile, File, Form, Header, HTTPException
from fastapi.responses import FileResponse, HTMLResponse
from fastapi.middleware.cors import CORSMiddleware

DATA = Path(os.getenv("IA_TV_DATA_DIR", "./data"))
MEDIA = DATA / "media"
DATA.mkdir(parents=True, exist_ok=True)
MEDIA.mkdir(parents=True, exist_ok=True)
DB = DATA / "catalogue.sqlite3"
ADMIN_TOKEN = os.getenv("IA_TV_ADMIN_TOKEN", "")
if not ADMIN_TOKEN:
    raise RuntimeError("Set IA_TV_ADMIN_TOKEN before starting the server")

app = FastAPI(title="IA TV Owner Media API")
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["GET","POST","DELETE"], allow_headers=["*"])

def db():
    con = sqlite3.connect(DB)
    con.row_factory = sqlite3.Row
    return con

with db() as con:
    con.execute("""CREATE TABLE IF NOT EXISTS videos (
        id TEXT PRIMARY KEY, title TEXT NOT NULL, kind TEXT NOT NULL,
        description TEXT DEFAULT '', language TEXT DEFAULT '',
        filename TEXT NOT NULL, mime TEXT NOT NULL, published INTEGER DEFAULT 1
    )""")

def owner(token):
    if not token or not secrets.compare_digest(token, ADMIN_TOKEN):
        raise HTTPException(401, "Owner authentication required")

@app.get("/health")
def health():
    return {"ok": True, "service": "IA TV Owner Media API"}

@app.get("/api/videos")
def videos():
    with db() as con:
        rows = con.execute("SELECT id,title,kind,description,language,published FROM videos WHERE published=1 ORDER BY rowid DESC").fetchall()
    return [dict(r, stream_url=f"/media/{r['id']}") for r in rows]

@app.post("/api/admin/videos")
async def upload_video(title: str = Form(...), kind: str = Form(...), description: str = Form(""),
                       language: str = Form(""), file: UploadFile = File(...),
                       x_ia_tv_admin_token: str = Header(default="")):
    owner(x_ia_tv_admin_token)
    if kind not in ("Movie", "Web Series", "Episode"):
        raise HTTPException(400, "kind must be Movie, Web Series, or Episode")
    ext = Path(file.filename or "").suffix.lower()
    if ext not in (".mp4", ".m4v", ".webm", ".mov", ".mkv"):
        raise HTTPException(415, "Unsupported video format")
    vid = secrets.token_urlsafe(12)
    dest = MEDIA / (vid + ext)
    size = 0
    with dest.open("wb") as out:
        while chunk := await file.read(1024 * 1024):
            size += len(chunk)
            if size > 5 * 1024 * 1024 * 1024:
                dest.unlink(missing_ok=True)
                raise HTTPException(413, "Maximum upload size is 5 GB")
            out.write(chunk)
    mime = mimetypes.guess_type(dest.name)[0] or "application/octet-stream"
    with db() as con:
        con.execute("INSERT INTO videos(id,title,kind,description,language,filename,mime) VALUES(?,?,?,?,?,?,?)",
                    (vid,title,kind,description,language,dest.name,mime))
    return {"ok": True, "id": vid, "stream_url": f"/media/{vid}"}

@app.get("/media/{video_id}")
def media(video_id: str):
    with db() as con:
        row = con.execute("SELECT filename,mime FROM videos WHERE id=? AND published=1",(video_id,)).fetchone()
    if not row:
        raise HTTPException(404, "Video not found")
    path = MEDIA / row["filename"]
    if not path.exists():
        raise HTTPException(404, "Media file missing")
    return FileResponse(path, media_type=row["mime"], filename=None)

@app.delete("/api/admin/videos/{video_id}")
def delete_video(video_id: str, x_ia_tv_admin_token: str = Header(default="")):
    owner(x_ia_tv_admin_token)
    with db() as con:
        row = con.execute("SELECT filename FROM videos WHERE id=?", (video_id,)).fetchone()
        if not row:
            raise HTTPException(404, "Video not found")
        con.execute("DELETE FROM videos WHERE id=?", (video_id,))
    (MEDIA / row["filename"]).unlink(missing_ok=True)
    return {"ok": True}
