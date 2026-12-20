#!/usr/bin/env python3
"""Gerät — a small native Linux client for NovelAI.

Image generation (V3 → V5), story continuation and chat through your own
NovelAI subscription. Your persistent API token is stored only on this
machine, in ~/.config/geraet/config.json (readable only by you).

Run with --install to add it to your application menu, --uninstall to remove.
"""

from __future__ import annotations

import base64
import hashlib
import html
import io
import json
import math
import os
import random
import re
import shutil
import ssl
import stat
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

from PySide6.QtCore import (QBuffer, QIODevice, QObject, QSize, QStandardPaths, Qt, QThread, QTimer,
                            QUrl, Signal, QRegularExpression)
from PySide6.QtGui import (QAction, QColor, QDesktopServices, QFont, QIcon,
                           QKeySequence, QPainter, QPainterPath, QPalette,
                           QPixmap, QRegularExpressionValidator, QShortcut,
                           QTextCharFormat, QTextCursor, QLinearGradient, QTransform,
                           QBrush, QRadialGradient, QImage,
                           QGuiApplication, QMatrix4x4, QQuaternion, QSurfaceFormat,
                           QVector3D, QVector4D)
from PySide6.QtOpenGL import (QOpenGLBuffer, QOpenGLShader, QOpenGLShaderProgram,
                              QOpenGLTexture, QOpenGLVertexArrayObject)
from PySide6.QtOpenGLWidgets import QOpenGLWidget
from shiboken6 import VoidPtr
from PySide6.QtWidgets import (QApplication, QCheckBox, QGridLayout, QStackedWidget, QComboBox, QDialog, QProxyStyle, QStyle,
                               QStyledItemDelegate, QSlider, QMenu, QColorDialog, QProgressDialog,
                               QGraphicsPixmapItem, QGraphicsScene, QGraphicsView,
                               QDialogButtonBox, QDoubleSpinBox, QFileDialog,
                               QFormLayout, QFrame, QGroupBox, QHBoxLayout,
                               QLabel, QLineEdit, QListWidget, QListWidgetItem,
                               QMainWindow, QMessageBox, QPlainTextEdit, QProgressBar,
                               QPushButton, QScrollArea, QSizePolicy, QSpinBox,
                               QSplitter, QTabWidget, QTextBrowser, QToolButton,
                               QVBoxLayout, QWidget)

APP_NAME = "Gerät"
RELEASE_REPO = "goose-sys-dev/Geraet"     # where new versions are published
OLD_RELEASE_REPO = "TheQuartzite/Gert"
APP_ID = "geraet"            # ASCII id: folders, launcher, icon
BIN_NAME = "Geraet"          # the app file
# The app used to be called NovelAI Desktop; these keep old installs, settings and
# older built-in updaters (v1.6.x) working across the rename.
LEGACY_NAME = "NovelAI Desktop"
LEGACY_ID = "novelai-desktop"
LEGACY_BIN = "NovelAI-Desktop"
VERSION = "2.7.0"

# Shown once after updating ("What's new"). Newest first.
CHANGELOG = [
    ("2.6.0", ["Android: Outbreak, a turn-based survival game about a werewolf and dragon infection (Game tab)"]),
    ("2.5.1", ["Android/iPad: the tag browser's Add button no longer hides behind the navigation bar"]),
    ("2.5.0", ["Tag browser (Tags… by the prompt): art styles, mediums and artists, with how often each is used",
               "Tag suggestions fill in from Danbooru when NovelAI suggests few; type artist: to look up artists"]),
    ("2.4.2", ["Android: fixed running out of memory after many images in one session"]),
    ("2.4.1", ["Updates now come from the project's new home, goose-sys-dev/Geraet (no token needed)"]),
    ("2.4.0", ["Story tab start page: genre & tags, Storyteller or Text Adventure, and scenarios to pick from",
               "Text Adventure mode: Do / Say / Story actions, like NovelAI's",
               "Import NovelAI .scenario files (with placeholders), or save your story as a scenario"]),
    ("2.3.1", ["On the 3D tab the status bar shows your Meshy credits instead of Anlas",
               "New theme: Frutiger Aero (dark)"]),
    ("2.3.0", ["Meshy 3D (F5): image, several views or text → 3D model; retexture, remesh, rig and animate it",
               "Right-click an image → Make 3D model; a built-in 3D viewer plays animations",
               "Models are downloaded into your 3D library right away (Meshy keeps them only 3 days)"]),
    ("2.2.1", ["Precise Reference now works on V5 Curated and Full, with the new Outfit reference",
               "V5: 'Prefer same outfit' for Character and Character & Style; Strength up to 5 (no Fidelity)"]),
    ("2.2.0", ["Gerät for iPad: the same app as on Android, installed with SideStore (Geraet.ipa on each release)"]),
    ("2.1.1", ["GOOSE.SYS pecks at bread while waiting for an image",
               "Timers for each image and the whole batch",
               "Send images to your phone or PC with KDE Connect",
               "New themes: Frutiger Aero, Frutiger Metro, Soviet and Vaporwave, each with a goose outfit"]),
    ("2.1.0", ["References: NovelAI's Precise Reference (character / style) and Vibe Transfer — add images in the "
               "Images tab or right-click any result → Use as reference",
               "Local engine: run your own checkpoints with LoRAs through ComfyUI (Settings → Local engine)",
               "Browse Civitai for LoRAs and download them in one click, trigger words included"]),
    ("2.0.0", ["Gerät for Android: the same app on phones and tablets (Images, Story, Chat, Stitch, DeviantArt, updates) — "
               "Geraet.apk is attached to each release"]),
    ("1.9.0", ["DeviantArt tag suggestions in the upload window's Tags box (re-link DeviantArt once to turn them on)"]),
    ("1.8.0", ["New logo: the Gerät unit", "Meet GOOSE.SYS, the mascot — in the status bar, the image viewer, "
               "error messages and the boot screen"]),
    ("1.7.0", ["NovelAI Desktop is now called Gerät — your settings, prompts and DeviantArt link carry over",
               "Updates now come from your private GitHub repo"]),
    ("1.6.1", ["Updates from a private GitHub repo (with a read-only token)"]),
    ("1.6.0", ["Built-in updater: new versions in your Downloads folder are found automatically — "
               "one click to install & restart", "Version shown in the title and status bar",
               "Optional automatic updates from a GitHub Releases page"]),
    ("1.5.0", ["Stitch tab (F4): join images vertically or side by side, lossless PNG export",
               "Upload to DeviantArt (Sta.sh or gallery) with AI labelling"]),
    ("1.4.0", ["Use any image as a base (img2img) with Strength and Noise"]),
    ("1.3.0", ["Tag suggestions while typing", "Retro terminal themes", "CRT static between batch images"]),
    ("1.2.0", ["Anlas cost on the Generate button", "Batches grouped in history", "Zoomable viewer"]),
    ("1.1.0", ["Live step-by-step preview while generating"]),
]

# Endpoints (overridable for testing)
IMAGE_BASE = os.environ.get("NAI_IMAGE_BASE", "https://image.novelai.net").rstrip("/")
TEXT_BASE = os.environ.get("NAI_TEXT_BASE", "https://text.novelai.net").rstrip("/")

USER_AGENT = f"Geraet/{VERSION} (Linux)"

IMAGE_MODELS = [
    ("NAI Diffusion V5 Curated", "nai-diffusion-5-curated"),
    ("NAI Diffusion V5 Full", "nai-diffusion-5-full"),
    ("NAI Diffusion V4.5 Full", "nai-diffusion-4-5-full"),
    ("NAI Diffusion V4.5 Curated", "nai-diffusion-4-5-curated"),
    ("NAI Diffusion V4 Full", "nai-diffusion-4-full"),
    ("NAI Diffusion V4 Curated", "nai-diffusion-4-curated-preview"),
    ("NAI Diffusion Anime V3", "nai-diffusion-3"),
    ("NAI Diffusion Furry V3", "nai-diffusion-furry-3"),
]

SAMPLERS = [
    ("Euler Ancestral", "k_euler_ancestral"),
    ("Euler", "k_euler"),
    ("DPM++ 2S Ancestral", "k_dpmpp_2s_ancestral"),
    ("DPM++ 2M", "k_dpmpp_2m"),
    ("DPM++ 2M SDE", "k_dpmpp_2m_sde"),
    ("DPM++ SDE", "k_dpmpp_sde"),
    ("DDIM (V3 only)", "ddim_v3"),
]
SCHEDULES = ["karras", "native", "exponential", "polyexponential"]

SIZE_PRESETS = [
    ("Portrait (832×1216)", 832, 1216),
    ("Landscape (1216×832)", 1216, 832),
    ("Square (1024×1024)", 1024, 1024),
    ("Small portrait (512×768)", 512, 768),
    ("Small landscape (768×512)", 768, 512),
    ("Large portrait (1024×1536)", 1024, 1536),
    ("Large landscape (1536×1024)", 1536, 1024),
    ("Custom", 0, 0),
]

QUALITY_V4 = "very aesthetic, masterpiece, no text"
QUALITY_V3 = "best quality, amazing quality, very aesthetic, absurdres"
UC_V4 = ("lowres, artistic error, film grain, scan artifacts, worst quality, bad quality, "
         "jpeg artifacts, very displeasing, chromatic aberration, dithering, halftone, "
         "screentone, multiple views, logo, too many watermarks, negative space, blank page")
UC_V3 = ("lowres, bad anatomy, bad hands, text, error, missing fingers, extra digit, "
         "fewer digits, cropped, worst quality, low quality, normal quality, jpeg artifacts, "
         "signature, watermark, username, blurry")

TIERS = {0: "Paper (free)", 1: "Tablet", 2: "Scroll", 3: "Opus"}
FALLBACK_TEXT_MODELS = ["glm-4-6", "glm-4-5"]


def is_v4_plus(model: str) -> bool:
    return model.startswith(("nai-diffusion-4", "nai-diffusion-5"))


# ----------------------------------------------------------------------------
# Config
# ----------------------------------------------------------------------------

def config_dir() -> Path:
    base = os.environ.get("XDG_CONFIG_HOME") or str(Path.home() / ".config")
    return Path(base) / APP_ID


class Config:
    def __init__(self):
        self.path = config_dir() / "config.json"
        legacy = config_dir().parent / LEGACY_ID / "config.json"
        if not self.path.exists() and legacy.exists():
            # carry settings over from the NovelAI Desktop days (token, prompts, themes…)
            try:
                self.path.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(legacy, self.path)
                os.chmod(self.path, stat.S_IRUSR | stat.S_IWUSR)
            except OSError:
                pass
        self.data: dict = {}
        try:
            self.data = json.loads(self.path.read_text("utf-8"))
        except (OSError, ValueError):
            self.data = {}

    def get(self, key, default=None):
        return self.data.get(key, default)

    def set(self, key, value):
        self.data[key] = value

    def save(self):
        self.path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.path.with_suffix(".tmp")
        # Create with owner-only permissions: the file holds the API token.
        fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            json.dump(self.data, fh, indent=2)
        os.chmod(tmp, stat.S_IRUSR | stat.S_IWUSR)
        os.replace(tmp, self.path)


# ----------------------------------------------------------------------------
# HTTP
# ----------------------------------------------------------------------------

class ApiError(Exception):
    pass


_SSL_CTX = None


def ssl_context() -> ssl.SSLContext:
    """System CAs plus fallbacks, so a bundled build finds certs on Fedora/Bazzite."""
    global _SSL_CTX
    if _SSL_CTX is None:
        ctx = ssl.create_default_context()
        extra = ["/etc/pki/tls/certs/ca-bundle.crt", "/etc/ssl/certs/ca-certificates.crt",
                 "/etc/ssl/cert.pem"]
        try:
            import certifi  # bundled in the binary build
            extra.append(certifi.where())
        except ImportError:
            pass
        for path in extra:
            if os.path.isfile(path):
                try:
                    ctx.load_verify_locations(cafile=path)
                except (ssl.SSLError, OSError):
                    pass
        _SSL_CTX = ctx
    return _SSL_CTX


def _friendly_error(status: int, body: bytes) -> str:
    msg = ""
    try:
        obj = json.loads(body.decode("utf-8", "replace"))
        if isinstance(obj, dict):
            msg = str(obj.get("message") or obj.get("error") or obj.get("detail") or "")
            if isinstance(obj.get("error"), dict):
                msg = str(obj["error"].get("message", msg))
    except ValueError:
        msg = body.decode("utf-8", "replace")[:300].strip()
    hints = {
        401: "Your API token was rejected. Open Settings and paste a fresh persistent API token.",
        402: "NovelAI says this needs an active subscription or more Anlas.",
        403: "Access denied for this request (subscription tier or Anlas).",
        429: "NovelAI is rate-limiting you (only one generation at a time). Wait a moment and try again.",
    }
    hint = hints.get(status, "")
    parts = [f"HTTP {status}"]
    if msg:
        parts.append(msg)
    if hint:
        parts.append(hint)
    return " — ".join(parts)


# How base images are uploaded. NovelAI accepts them base64-encoded inside the JSON
# (what the ComfyUI plugin does); newer clients send them as multipart attachments.
# We start with JSON and switch for the session if NovelAI refuses it.
UPLOAD = {"multipart": False}


def multipart_body(body: dict) -> tuple[bytes, str]:
    """Encode like NovelAI's web client: a 'request' JSON part plus one part per image,
    with the image fields in the JSON replaced by their part names."""
    sent = json.loads(json.dumps(body))
    params = sent.get("parameters", {})
    parts: list[tuple[str, bytes, str]] = []
    for field in ("image", "mask"):
        if params.get(field):
            parts.append((field, base64.b64decode(params[field]), "image/png"))
            params[field] = field
    parts.append(("request", json.dumps(sent, separators=(",", ":")).encode("utf-8"), "application/json"))
    boundary = f"----NovelAIDesktop{random.getrandbits(64):016x}"
    out = io.BytesIO()
    for name, data, ctype in parts:
        out.write(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"; filename=\"blob\"\r\n"
                  f"Content-Type: {ctype}\r\n\r\n".encode())
        out.write(data)
        out.write(b"\r\n")
    out.write(f"--{boundary}--\r\n".encode())
    return out.getvalue(), f"multipart/form-data; boundary={boundary}"


def open_request(method: str, url: str, token: str, body=None, accept="application/json",
                 timeout=300, multipart=False):
    data = None
    headers = {"User-Agent": USER_AGENT, "Accept": accept}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if body is not None and multipart:
        data, headers["Content-Type"] = multipart_body(body)
    elif body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        ctx = ssl_context() if url.startswith("https") else None
        return urllib.request.urlopen(req, timeout=timeout, context=ctx)
    except urllib.error.HTTPError as e:
        raise ApiError(_friendly_error(e.code, e.read() or b"")) from None
    except urllib.error.URLError as e:
        raise ApiError(f"Could not reach NovelAI: {e.reason}") from None
    except (TimeoutError, OSError) as e:
        raise ApiError(f"Network error: {e}") from None


def request_bytes(method, url, token, body=None, accept="application/json", timeout=300) -> bytes:
    with open_request(method, url, token, body, accept, timeout) as resp:
        return resp.read()


def request_json(method, url, token, body=None, timeout=60):
    raw = request_bytes(method, url, token, body, timeout=timeout)
    try:
        return json.loads(raw.decode("utf-8"))
    except ValueError:
        raise ApiError("NovelAI returned an unexpected (non-JSON) response.") from None


def extract_images(raw: bytes) -> list[bytes]:
    if raw[:8] == b"\x89PNG\r\n\x1a\n":
        return [raw]
    try:
        with zipfile.ZipFile(io.BytesIO(raw)) as zf:
            names = sorted(n for n in zf.namelist() if n.lower().endswith((".png", ".webp", ".jpg")))
            return [zf.read(n) for n in names]
    except zipfile.BadZipFile:
        snippet = raw[:200].decode("utf-8", "replace")
        raise ApiError(f"NovelAI returned something that isn't an image: {snippet}") from None


def image_ext(data: bytes) -> str:
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "webp"
    if data[:3] == b"\xff\xd8\xff":
        return "jpg"
    return "png"


OPUS_FREE_PIXELS = 1024 * 1024
OPUS_FREE_STEPS = 28


def anlas_per_image(model: str, w: int, h: int, steps: int, strength: float = 1.0) -> int:
    """NovelAI's web-UI pricing (as reverse-engineered by the open-source novelai-sdk).
    For img2img the cost scales with strength."""
    area = w * h
    step_factor = 1 / 1.06521739 if model.endswith("-medium") else 1.0
    base = math.ceil(2.951823174884865e-6 * area + 5.753298233447344e-7 * area * steps * step_factor)
    return max(math.ceil(base * strength), 2)


def estimate_anlas(model, w, h, steps, count, account, img2img_strength=None, refs=None) -> dict:
    """Cost of `count` sequential single-image requests (how this app sends batches).
    refs: {"mode": "precise"|"vibe", "count": n, "new_vibes": n} for NovelAI references."""
    if is_local(model):
        return {"per": 0, "total": 0, "free": True, "label": "Local · free",
                "detail": f"Runs on your own ComfyUI at {w}×{h}, {steps} steps — no Anlas used."}
    est = _estimate_nai(model, w, h, steps, count, account, img2img_strength)
    if not refs or not refs.get("count"):
        return est
    if refs["mode"] == "precise":
        extra = PRECISE_COST * refs["count"] * count
        why = (f"Precise Reference adds about {PRECISE_COST} Anlas per image for each reference "
               f"({refs['count']} × {count} image{'s' if count > 1 else ''}), even with Opus.")
    else:
        extra = VIBE_ENCODE_COST * refs.get("new_vibes", 0)
        why = (f"{refs.get('new_vibes', 0)} new vibe(s) to encode at {VIBE_ENCODE_COST} Anlas each, "
               "once; encoded vibes are reused for free." if extra else
               "Vibes are already encoded, so they add nothing.")
    if extra:
        est["total"] += extra
        est["label"] = (f"{extra} Anlas" if est["free"] else f"{est['total']} Anlas")
        est["free"] = False
    est["detail"] += "\n\n" + why
    return est


def _estimate_nai(model, w, h, steps, count, account, img2img_strength=None) -> dict:
    i2i = img2img_strength is not None
    per = anlas_per_image(model, w, h, steps, img2img_strength if i2i else 1.0)
    acct = account or {}
    opus = acct.get("tier") == 3 and acct.get("active", True)
    within = w * h <= OPUS_FREE_PIXELS and steps <= OPUS_FREE_STEPS
    v5 = model.startswith("nai-diffusion-5")
    usage = acct.get("usage") if isinstance(acct.get("usage"), dict) else None
    v5_out = bool(v5 and usage and (usage.get("isNegative") or (isinstance(usage.get("percent"), (int, float))
                                                                  and usage["percent"] <= 0)))
    # NovelAI: Opus free generation doesn't apply when another image is used as a base.
    free = bool(opus and within and not v5_out and not i2i)
    total = 0 if free else per * count
    if free:
        label = "Free"
        detail = (f"Free with Opus: {w}×{h}, {steps} steps, one image per request.\n"
                  f"(Without Opus this would be {per} Anlas per image.)")
        if count > 1:
            detail += ("\n\nThis app sends a batch as separate one-image requests, "
                       "so each one still qualifies as free.")
        if v5 and usage and isinstance(usage.get("percent"), (int, float)):
            label = f"Free ({usage['percent']}% of V5 allowance left)"
            detail += f"\n\nV5 uses your Opus weekly allowance: {usage['percent']}% left."
    else:
        label = f"{per} Anlas" if count == 1 else f"{count} × {per} = {total} Anlas"
        reasons = []
        if i2i:
            reasons.append("using a base image (img2img) always costs Anlas; cost scales with strength")
        if not acct:
            reasons.append("account info not loaded yet")
        elif not opus:
            reasons.append("Opus free generation needs an active Opus subscription")
        if opus and not within and not i2i:
            reasons.append("over Opus free limits (max 1024×1024 pixels' worth and 28 steps)")
        if opus and v5_out:
            reasons.append("V5 Opus allowance used up for now")
        detail = f"About {per} Anlas per image at {w}×{h}, {steps} steps" + (
            f", strength {img2img_strength:.2f}." if i2i else ".")
        if reasons:
            detail += "\nNot free: " + "; ".join(reasons) + "."
    detail += "\n\nEstimate using NovelAI's website formula; the actual amount is shown after generating."
    return {"per": per, "total": total, "free": free, "label": label, "detail": detail}


def suggest_tags(token: str, model: str, prompt: str) -> list[dict]:
    """NovelAI's tag autocomplete (free — no Anlas)."""
    q = urllib.parse.urlencode({"model": model, "prompt": prompt})
    obj = request_json("GET", f"{IMAGE_BASE}/ai/generate-image/suggest-tags?{q}", token, timeout=15)
    tags = obj.get("tags", []) if isinstance(obj, dict) else []
    return [t for t in tags if isinstance(t, dict) and t.get("tag")]


# ----------------------------------------------------------------------------
# DeviantArt (official OAuth 2.1 API with PKCE — the user registers their own free app)
# ----------------------------------------------------------------------------

DA_BASE = os.environ.get("DA_BASE", "https://www.deviantart.com").rstrip("/")
DA_SCOPES = "basic user browse stash publish"   # browse: tag suggestions
DA_DEFAULT_PORT = 8457


def da_redirect_uri(port: int) -> str:
    return f"http://localhost:{port}/callback"


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def pkce_pair() -> tuple[str, str]:
    verifier = b64url(os.urandom(48))
    challenge = b64url(hashlib.sha256(verifier.encode("ascii")).digest())
    return verifier, challenge


def da_authorize_url(client_id: str, port: int, challenge: str, state: str) -> str:
    q = urllib.parse.urlencode({"response_type": "code", "client_id": client_id,
                                "redirect_uri": da_redirect_uri(port), "scope": DA_SCOPES,
                                "state": state, "code_challenge": challenge,
                                "code_challenge_method": "S256"})
    return f"{DA_BASE}/oauth2/authorize?{q}"


def _da_check(obj) -> dict:
    # DeviantArt sometimes returns an error body with HTTP 200 — always inspect it.
    if not isinstance(obj, dict):
        raise ApiError("DeviantArt returned an unexpected response.")
    if obj.get("status") == "error" or obj.get("error"):
        desc = obj.get("error_description") or obj.get("error") or "unknown error"
        details = obj.get("error_details")
        if isinstance(details, dict) and details:
            desc += " (" + "; ".join(f"{k}: {v}" for k, v in details.items()) + ")"
        raise ApiError(f"DeviantArt: {desc}")
    return obj


def da_post_form(url: str, fields: list[tuple[str, str]], token: str | None = None) -> dict:
    data = urllib.parse.urlencode(fields).encode("ascii")
    headers = {"User-Agent": USER_AGENT, "Content-Type": "application/x-www-form-urlencoded",
               "Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return _da_send(urllib.request.Request(url, data=data, headers=headers, method="POST"))


def _da_send(req) -> dict:
    try:
        ctx = ssl_context() if req.full_url.startswith("https") else None
        with urllib.request.urlopen(req, timeout=300, context=ctx) as resp:
            return _da_check(json.loads(resp.read().decode("utf-8")))
    except urllib.error.HTTPError as e:
        body = e.read() or b""
        try:
            _da_check(json.loads(body.decode("utf-8")))
        except ValueError:
            pass
        except ApiError as inner:
            raise ApiError(f"{inner} (HTTP {e.code})") from None
        raise ApiError(f"DeviantArt: HTTP {e.code}") from None
    except urllib.error.URLError as e:
        raise ApiError(f"Could not reach DeviantArt: {e.reason}") from None
    except ValueError:
        raise ApiError("DeviantArt returned something that isn't JSON.") from None


def da_exchange_code(client_id, secret, code, verifier, port) -> dict:
    fields = [("grant_type", "authorization_code"), ("code", code), ("client_id", client_id),
              ("redirect_uri", da_redirect_uri(port)), ("code_verifier", verifier)]
    if secret:
        fields.append(("client_secret", secret))
    return da_post_form(f"{DA_BASE}/oauth2/token", fields)


def da_refresh(client_id, secret, refresh_token) -> dict:
    fields = [("grant_type", "refresh_token"), ("refresh_token", refresh_token), ("client_id", client_id)]
    if secret:
        fields.append(("client_secret", secret))
    return da_post_form(f"{DA_BASE}/oauth2/token", fields)


class DeviantArtAccount:
    """Keeps the linked account's tokens in the config and refreshes them as needed.
    (Access tokens last an hour; refresh tokens three months.)"""

    def __init__(self, cfg: Config):
        self.cfg = cfg

    @property
    def data(self) -> dict:
        return self.cfg.get("deviantart", {}) or {}

    def update(self, **kw):
        d = dict(self.data)
        d.update(kw)
        self.cfg.set("deviantart", d)
        self.cfg.save()

    @property
    def linked(self) -> bool:
        return bool(self.data.get("refresh_token") or self.data.get("access_token"))

    @property
    def can_browse(self) -> bool | None:
        """True/False if we know whether the link includes the 'browse' permission, None if unknown."""
        scope = self.data.get("scope")
        return None if scope is None else "browse" in scope.split()

    def store_tokens(self, tok: dict):
        if tok.get("scope"):
            self.update(scope=tok["scope"])
        self.update(access_token=tok.get("access_token"),
                    refresh_token=tok.get("refresh_token") or self.data.get("refresh_token"),
                    expires_at=time.time() + int(tok.get("expires_in", 3600)))

    def token(self) -> str:
        d = self.data
        if d.get("access_token") and d.get("expires_at", 0) > time.time() + 60:
            return d["access_token"]
        if not d.get("refresh_token"):
            raise ApiError("DeviantArt isn't linked yet — open Settings → DeviantArt → Link account.")
        try:
            tok = da_refresh(d.get("client_id", ""), d.get("client_secret", ""), d["refresh_token"])
        except ApiError as e:
            raise ApiError(f"{e}\n\nYour DeviantArt link may have expired (they last three months). "
                           "Open Settings → DeviantArt and link the account again.") from None
        self.store_tokens(tok)
        return tok["access_token"]

    def unlink(self):
        d = dict(self.data)
        for k in ("access_token", "refresh_token", "expires_at", "username"):
            d.pop(k, None)
        self.cfg.set("deviantart", d)
        self.cfg.save()


def da_whoami(token: str) -> str:
    req = urllib.request.Request(f"{DA_BASE}/api/v1/oauth2/user/whoami",
                                 headers={"User-Agent": USER_AGENT, "Authorization": f"Bearer {token}",
                                          "Accept": "application/json"})
    return _da_send(req).get("username", "")


def da_tag_search(account: "DeviantArtAccount", prefix: str) -> list[dict]:
    """DeviantArt's own tag autocomplete (needs the 'browse' permission)."""
    prefix = "".join(ch for ch in prefix.strip().replace(" ", "_") if ch.isalnum() or ch == "_")
    if len(prefix) < 3:
        return []
    token = account.token()
    q = urllib.parse.urlencode({"tag_name": prefix})
    req = urllib.request.Request(f"{DA_BASE}/api/v1/oauth2/browse/tags/search?{q}",
                                 headers={"User-Agent": USER_AGENT, "Authorization": f"Bearer {token}",
                                          "Accept": "application/json"})
    res = _da_send(req).get("results", [])
    return [{"tag": r["tag_name"]} for r in res if isinstance(r, dict) and r.get("tag_name")][:10]


def clean_da_tags(raw: str) -> list[str]:
    """DeviantArt tags: letters, numbers and underscores only. Comma-separated phrases
    become one tag each ("silver hair" → silver_hair)."""
    import re
    tags = []
    for piece in re.split(r"[,\n#]+", raw):
        t = re.sub(r"[^0-9A-Za-z_]+", "_", piece.strip())
        t = re.sub(r"_+", "_", t).strip("_")[:50]
        if t and t.lower() not in (x.lower() for x in tags):
            tags.append(t)
    return tags[:30]


def da_upload(account: DeviantArtAccount, png: bytes, filename: str, meta: dict, progress=None) -> dict:
    """Uploads to Sta.sh, then (optionally) publishes to the gallery.
    meta: title, description, tags[list], publish, mature(None|'moderate'|'strict'),
          mature_classes[list], noai, allow_comments, agree."""
    token = account.token()
    if progress:
        progress("Uploading to Sta.sh…")
    fields = [("title", meta["title"][:50]), ("artist_comments", meta.get("description", "")),
              ("is_ai_generated", "true"), ("noai", "true" if meta.get("noai", True) else "false")]
    fields += [("tags[]", t) for t in meta.get("tags", [])]
    boundary = f"----NovelAIDesktopDA{random.getrandbits(64):016x}"
    out = io.BytesIO()
    for k, v in fields:
        out.write(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n".encode())
        out.write(str(v).encode("utf-8"))
        out.write(b"\r\n")
    safe_name = "".join(ch for ch in filename if ch.isalnum() or ch in "._-") or "image.png"
    out.write(f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{safe_name}\"\r\n"
              "Content-Type: image/png\r\n\r\n".encode())
    out.write(png)
    out.write(f"\r\n--{boundary}--\r\n".encode())
    req = urllib.request.Request(f"{DA_BASE}/api/v1/oauth2/stash/submit", data=out.getvalue(), method="POST",
                                 headers={"User-Agent": USER_AGENT, "Authorization": f"Bearer {token}",
                                          "Accept": "application/json",
                                          "Content-Type": f"multipart/form-data; boundary={boundary}"})
    sub = _da_send(req)
    itemid = sub.get("itemid")
    if not itemid:
        raise ApiError("DeviantArt accepted the upload but didn't return a Sta.sh item id.")
    stash_url = f"https://sta.sh/0{int(itemid):x}"
    if not meta.get("publish"):
        return {"url": stash_url, "published": False, "itemid": itemid}
    if progress:
        progress("Publishing to your gallery…")
    pf = [("itemid", str(itemid)), ("is_ai_generated", "true"),
          ("noai", "true" if meta.get("noai", True) else "false"),
          ("is_mature", "true" if meta.get("mature") else "false"),
          ("allow_comments", "true" if meta.get("allow_comments", True) else "false"),
          ("agree_submission", "true" if meta.get("agree") else "false"),
          ("agree_tos", "true" if meta.get("agree") else "false")]
    if meta.get("mature"):
        pf.append(("mature_level", meta["mature"]))
        pf += [("mature_classification[]", c) for c in meta.get("mature_classes", [])]
    pf += [("tags[]", t) for t in meta.get("tags", [])]
    pub = da_post_form(f"{DA_BASE}/api/v1/oauth2/stash/publish", pf, token)
    return {"url": pub.get("url") or stash_url, "published": True, "itemid": itemid,
            "deviationid": pub.get("deviationid")}


def account_info(token: str) -> dict:
    sub = request_json("GET", f"{IMAGE_BASE}/user/subscription", token)
    steps = sub.get("trainingStepsLeft") or {}
    anlas = int(steps.get("fixedTrainingStepsLeft", 0) or 0) + int(steps.get("purchasedTrainingSteps", 0) or 0)
    return {"tier": sub.get("tier", 0), "active": sub.get("active", False), "anlas": anlas,
            "usage": sub.get("usage")}


def list_text_models(token: str) -> list[str]:
    obj = request_json("GET", f"{TEXT_BASE}/oa/v1/models", token)
    items = obj.get("data", obj if isinstance(obj, list) else [])
    ids = [m.get("id") for m in items if isinstance(m, dict) and m.get("id")]
    return ids or list(FALLBACK_TEXT_MODELS)


# ----------------------------------------------------------------------------
# Image payload
# ----------------------------------------------------------------------------

def build_image_payload(model, prompt, negative, width, height, steps, scale, cfg_rescale,
                        sampler, schedule, seed, variety_boost, characters, base=None):
    """base: optional {"image": base64 PNG at width×height, "strength": 0-1, "noise": 0-1}."""
    params = {
        "params_version": 4 if model.startswith("nai-diffusion-5") else 3,
        "width": width,
        "height": height,
        "scale": scale,
        "sampler": sampler,
        "steps": steps,
        "n_samples": 1,
        "seed": seed,
        "extra_noise_seed": seed,
        "negative_prompt": negative,
        "cfg_rescale": cfg_rescale,
        "noise_schedule": schedule,
        "prefer_brownian": True,
        "legacy": False,
        "legacy_v3_extend": False,
        "add_original_image": True,
        "dynamic_thresholding": False,
        "controlnet_strength": 1,
    }
    if variety_boost:
        if "4-5" in model:
            params["skip_cfg_above_sigma"] = 58
        elif model.startswith("nai-diffusion-4"):
            params["skip_cfg_above_sigma"] = 19
    if is_v4_plus(model):
        chars = [c for c in characters if c.get("prompt", "").strip()]
        centre = {"x": 0.5, "y": 0.5}
        params.update({
            "legacy_uc": False,
            "use_coords": False,
            "characterPrompts": [{"prompt": c["prompt"], "uc": c.get("uc", ""),
                                  "center": centre, "enabled": True} for c in chars],
            "v4_prompt": {
                "caption": {"base_caption": prompt,
                            "char_captions": [{"char_caption": c["prompt"], "centers": [centre]}
                                              for c in chars]},
                "use_coords": False,
                "use_order": True,
            },
            "v4_negative_prompt": {
                "caption": {"base_caption": negative,
                            "char_captions": [{"char_caption": c.get("uc", ""), "centers": [centre]}
                                              for c in chars]},
                "legacy_uc": False,
            },
        })
    else:
        params.update({"sm": False, "sm_dyn": False})
    action = "generate"
    if base and base.get("image"):
        action = "img2img"
        params.update({"image": base["image"], "strength": round(float(base["strength"]), 2),
                       "noise": round(float(base["noise"]), 2)})
    return {"input": prompt, "model": model, "action": action, "parameters": params}


# ----------------------------------------------------------------------------
# NovelAI references: Vibe Transfer (V4/V4.5) and Precise Reference (V4.5 and V5)
# ----------------------------------------------------------------------------

REF_TYPES = [("Character", "character"), ("Style", "style"), ("Character & Style", "character&style"),
             ("Outfit (V5)", "costume")]
PRECISE_CANVASES = [(1024, 1536), (1536, 1024), (1472, 1472)]     # V4.5: letterboxed onto one of these
# V5: the 97 aspect buckets NovelAI's encoder accepts (≈1 MP); the image is scaled to cover and centre-cropped.
V5_REF_BUCKETS = [
    (256, 4096), (256, 4032), (256, 3968), (256, 3904), (256, 3840), (256, 3776), (256, 3712), (256, 3648),
    (256, 3584), (256, 3520), (256, 3456), (256, 3392), (256, 3328), (320, 3264), (320, 3200), (320, 3136),
    (320, 3072), (320, 3008), (320, 2944), (320, 2880), (320, 2816), (320, 2752), (384, 2688), (384, 2624),
    (384, 2560), (384, 2496), (384, 2432), (384, 2368), (448, 2304), (448, 2240), (448, 2176), (448, 2112),
    (512, 2048), (512, 1984), (512, 1920), (512, 1856), (576, 1792), (576, 1728), (576, 1664), (640, 1600),
    (640, 1536), (704, 1472), (704, 1408), (768, 1344), (768, 1280), (832, 1216), (896, 1152), (960, 1088),
    (1024, 1024), (1088, 960), (1152, 896), (1216, 832), (1280, 768), (1344, 768), (1408, 704), (1472, 704),
    (1536, 640), (1600, 640), (1664, 576), (1728, 576), (1792, 576), (1856, 512), (1920, 512), (1984, 512),
    (2048, 512), (2112, 448), (2176, 448), (2240, 448), (2304, 448), (2368, 384), (2432, 384), (2496, 384),
    (2560, 384), (2624, 384), (2688, 384), (2752, 320), (2816, 320), (2880, 320), (2944, 320), (3008, 320),
    (3072, 320), (3136, 320), (3200, 320), (3264, 320), (3328, 256), (3392, 256), (3456, 256), (3520, 256),
    (3584, 256), (3648, 256), (3712, 256), (3776, 256), (3840, 256), (3904, 256), (3968, 256), (4032, 256),
    (4096, 256),
]

PRECISE_COST = 5        # NovelAI: Precise Reference adds 5 Anlas to each image (per reference)
VIBE_ENCODE_COST = 2    # NovelAI: encoding a new vibe costs 2 Anlas (cached afterwards)
MAX_REFS = {"precise": 4, "vibe": 4}


def supports_vibe(model: str) -> bool:
    return model.startswith("nai-diffusion-4")          # V4 and V4.5 (not V3/V5 for now)


def supports_precise(model: str) -> bool:
    return model.startswith(("nai-diffusion-4-5", "nai-diffusion-5"))


def is_v5(model: str) -> bool:
    return (model or "").startswith("nai-diffusion-5")


def precise_caption(kind: str, prefer_outfit: bool, v5: bool) -> str | None:
    """What NovelAI expects in base_caption. V5 adds Outfit ("costume") and the 'Prefer same outfit'
    switch: on for Character → character_mainoutfit; off for Character & Style → character&style_anyoutfit.
    V4.5 has neither, so outfit references are left out there (None)."""
    if not v5:
        return None if kind == "costume" else kind
    if kind == "character" and prefer_outfit:
        return "character_mainoutfit"
    if kind == "character&style" and not prefer_outfit:
        return "character&style_anyoutfit"
    return kind


def vibe_cache_dir() -> Path:
    base = os.environ.get("XDG_CACHE_HOME") or str(Path.home() / ".cache")
    return Path(base) / APP_ID / "vibes"


def vibe_cache_key(image_b64: str, info: float, model: str) -> str:
    h = hashlib.sha256(image_b64.encode("ascii")).hexdigest()[:32]
    return f"{h}_{round(float(info), 2)}_{model}"


def vibe_is_cached(image_b64: str, info: float, model: str) -> bool:
    return (vibe_cache_dir() / (vibe_cache_key(image_b64, info, model) + ".vibe")).exists()


def encode_vibe(token: str, image_b64: str, info: float, model: str) -> tuple[str, bool]:
    """Returns (encoded vibe as base64, came_from_cache). Encodings are kept on disk so
    the same image + Information Extracted + model is only paid for once."""
    path = vibe_cache_dir() / (vibe_cache_key(image_b64, info, model) + ".vibe")
    if path.exists():
        return path.read_text().strip(), True
    raw = request_bytes("POST", f"{IMAGE_BASE}/ai/encode-vibe", token,
                        {"image": image_b64, "information_extracted": round(float(info), 2), "model": model},
                        accept="*/*", timeout=120)
    if not raw or raw[:1] == b"{":
        raise ApiError("NovelAI didn't return a vibe encoding.")
    enc = base64.b64encode(raw).decode("ascii")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(enc)
    return enc, False


def attach_references(payload: dict, refs: dict | None, token: str, progress=None) -> None:
    """refs: {"mode": "precise"|"vibe", "items": [{"image": b64, "type", "strength", "fidelity", "info"}]}.
    Vibe images are encoded (or taken from the cache) here, so call this off the UI thread."""
    if not refs or not refs.get("items"):
        return
    p = payload["parameters"]
    items = refs["items"]
    if refs.get("mode") == "precise":
        # items are already resolved for the model: image (canvas or bucket), caption, strength, secondary
        p["director_reference_images"] = [it["image"] for it in items]
        p["director_reference_descriptions"] = [
            {"caption": {"base_caption": it["caption"], "char_captions": []}, "legacy_uc": False} for it in items]
        p["director_reference_information_extracted"] = [1.0 for _ in items]
        p["director_reference_strength_values"] = [round(float(it.get("strength", 1.0)), 2) for it in items]
        p["director_reference_secondary_strength_values"] = [round(float(it.get("secondary", 0.0)), 2)
                                                             for it in items]
    else:
        enc = []
        for n, it in enumerate(items):
            if progress and not vibe_is_cached(it["image"], it.get("info", 1.0), payload["model"]):
                progress(f"Encoding vibe {n + 1} of {len(items)} (2 Anlas, once)…")
            enc.append(encode_vibe(token, it["image"], it.get("info", 1.0), payload["model"])[0])
        p["reference_image_multiple"] = enc
        p["reference_strength_multiple"] = [round(float(it.get("strength", 0.6)), 2) for it in items]
        p["normalize_reference_strength_multiple"] = True


# ----------------------------------------------------------------------------
# Local engine: ComfyUI (real LoRAs from Civitai, running on your own GPU)
# ----------------------------------------------------------------------------

LOCAL_PREFIX = "local:"
COMFY_DEFAULT_URL = "http://127.0.0.1:8188"
COMFY_SAMPLERS = {"k_euler_ancestral": "euler_ancestral", "k_euler": "euler",
                  "k_dpmpp_2s_ancestral": "dpmpp_2s_ancestral", "k_dpmpp_2m": "dpmpp_2m",
                  "k_dpmpp_2m_sde": "dpmpp_2m_sde", "k_dpmpp_sde": "dpmpp_sde", "ddim_v3": "ddim"}
COMFY_SCHEDULES = {"karras": "karras", "native": "normal", "exponential": "exponential",
                   "polyexponential": "karras"}
QUALITY_LOCAL = "masterpiece, best quality, very aesthetic, absurdres"
UC_LOCAL = ("lowres, bad anatomy, bad hands, text, error, missing fingers, extra digit, fewer digits, "
            "cropped, worst quality, low quality, jpeg artifacts, signature, watermark, blurry")


def is_local(model: str | None) -> bool:
    return bool(model) and model.startswith(LOCAL_PREFIX)


def local_display_name(filename: str) -> str:
    stem = filename.replace("\\", "/").rsplit("/", 1)[-1]
    return stem.rsplit(".", 1)[0] if "." in stem else stem


def _comfy_url(base: str) -> str:
    base = (base or COMFY_DEFAULT_URL).strip().rstrip("/")
    return base if base.startswith(("http://", "https://")) else "http://" + base


def comfy_request(base: str, path: str, body=None, raw=False, timeout=30, ctype=None):
    url = _comfy_url(base) + path
    headers = {"User-Agent": USER_AGENT}
    data = None
    if body is not None:
        if isinstance(body, bytes):
            data = body
            headers["Content-Type"] = ctype or "application/octet-stream"
        else:
            data = json.dumps(body).encode("utf-8")
            headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=data, headers=headers, method="POST" if data is not None else "GET")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            out = r.read()
    except urllib.error.HTTPError as e:
        detail = (e.read() or b"")[:600].decode("utf-8", "replace")
        try:
            obj = json.loads(detail)
            err = obj.get("error") or {}
            msg = err.get("message") if isinstance(err, dict) else str(err)
            nodes = obj.get("node_errors") or {}
            extra = "; ".join(f"{e2.get('message')} ({e2.get('details')})" for ne in nodes.values()
                              for e2 in ne.get("errors", []) if isinstance(e2, dict))
            detail = (msg or detail) + (f" — {extra}" if extra else "")
        except ValueError:
            pass
        raise ApiError(f"ComfyUI: HTTP {e.code} {detail}".strip()) from None
    except (urllib.error.URLError, OSError) as e:
        reason = getattr(e, "reason", e)
        raise ApiError(f"Couldn't reach ComfyUI at {_comfy_url(base)} ({reason}). Is it running? "
                       "For other devices on your network, start it with --listen.") from None
    if raw:
        return out
    try:
        return json.loads(out.decode("utf-8"))
    except ValueError:
        raise ApiError("ComfyUI returned something that isn't JSON — is that URL really ComfyUI?") from None


def comfy_models(base: str) -> dict:
    """{"checkpoints": [...], "loras": [...]} as ComfyUI lists them (paths relative to its model folders)."""
    def options(node, field):
        info = comfy_request(base, f"/object_info/{node}", timeout=15)
        spec = (info.get(node, {}).get("input", {}).get("required", {}) or {}).get(field)
        if isinstance(spec, list) and spec:
            first = spec[0]
            if isinstance(first, list):
                return [str(x) for x in first]
            if isinstance(first, str) and len(spec) > 1 and isinstance(spec[1], dict):
                return [str(x) for x in spec[1].get("options", [])]      # newer COMBO format
        return []
    return {"checkpoints": options("CheckpointLoaderSimple", "ckpt_name"),
            "loras": options("LoraLoader", "lora_name")}


def build_comfy_workflow(ckpt, loras, prompt, negative, width, height, steps, cfg_scale,
                         sampler, schedule, seed, clip_skip=1, base_name=None, denoise=1.0) -> dict:
    """A standard text-to-image (or img2img) graph with a chain of LoraLoaders."""
    wf: dict = {"1": {"class_type": "CheckpointLoaderSimple", "inputs": {"ckpt_name": ckpt}}}
    model_ref, clip_ref = ["1", 0], ["1", 1]
    for i, lo in enumerate(l for l in loras if l.get("name")):
        nid = str(100 + i)
        w = round(float(lo.get("strength", 1.0)), 2)
        wf[nid] = {"class_type": "LoraLoader",
                   "inputs": {"lora_name": lo["name"], "strength_model": w,
                              "strength_clip": round(float(lo.get("clip", w)), 2),
                              "model": model_ref, "clip": clip_ref}}
        model_ref, clip_ref = [nid, 0], [nid, 1]
    wf["2"] = {"class_type": "CLIPSetLastLayer",
               "inputs": {"stop_at_clip_layer": -max(1, int(clip_skip)), "clip": clip_ref}}
    wf["3"] = {"class_type": "CLIPTextEncode", "inputs": {"text": prompt, "clip": ["2", 0]}}
    wf["4"] = {"class_type": "CLIPTextEncode", "inputs": {"text": negative, "clip": ["2", 0]}}
    if base_name is not None:
        wf["5"] = {"class_type": "LoadImage", "inputs": {"image": base_name}}
        wf["6"] = {"class_type": "VAEEncode", "inputs": {"pixels": ["5", 0], "vae": ["1", 2]}}
    else:
        wf["6"] = {"class_type": "EmptyLatentImage", "inputs": {"width": width, "height": height, "batch_size": 1}}
        denoise = 1.0
    wf["7"] = {"class_type": "KSampler",
               "inputs": {"seed": int(seed), "steps": int(steps), "cfg": round(float(cfg_scale), 2),
                          "sampler_name": COMFY_SAMPLERS.get(sampler, sampler),
                          "scheduler": COMFY_SCHEDULES.get(schedule, schedule),
                          "denoise": round(float(denoise), 2), "model": model_ref,
                          "positive": ["3", 0], "negative": ["4", 0], "latent_image": ["6", 0]}}
    wf["8"] = {"class_type": "VAEDecode", "inputs": {"samples": ["7", 0], "vae": ["1", 2]}}
    wf["9"] = {"class_type": "SaveImage", "inputs": {"filename_prefix": "Geraet", "images": ["8", 0]}}
    return wf


def comfy_upload(base: str, png: bytes, name="geraet_base.png") -> str:
    boundary = f"----Geraet{random.getrandbits(64):016x}"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"{name}\"\r\n"
            "Content-Type: image/png\r\n\r\n").encode() + png + (
            f"\r\n--{boundary}\r\nContent-Disposition: form-data; name=\"overwrite\"\r\n\r\ntrue"
            f"\r\n--{boundary}--\r\n").encode()
    res = comfy_request(base, "/upload/image", body, ctype=f"multipart/form-data; boundary={boundary}", timeout=120)
    sub = res.get("subfolder") or ""
    return f"{sub}/{res['name']}" if sub else res["name"]


class MiniWebSocket:
    """Just enough of RFC 6455 to read ComfyUI's progress/preview messages (no extra library)."""

    def __init__(self, url: str, timeout=15.0):
        import socket
        u = urllib.parse.urlparse(url)
        if u.scheme not in ("ws", "wss"):
            raise ApiError("Bad websocket URL")
        port = u.port or (443 if u.scheme == "wss" else 80)
        sock = socket.create_connection((u.hostname, port), timeout=timeout)
        if u.scheme == "wss":
            sock = ssl_context().wrap_socket(sock, server_hostname=u.hostname)
        key = base64.b64encode(os.urandom(16)).decode()
        path = (u.path or "/") + (f"?{u.query}" if u.query else "")
        sock.sendall((f"GET {path} HTTP/1.1\r\nHost: {u.hostname}:{port}\r\nUpgrade: websocket\r\n"
                      f"Connection: Upgrade\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n"
                      f"User-Agent: {USER_AGENT}\r\n\r\n").encode())
        self.sock, self.buf = sock, b""
        head = self._read_until(b"\r\n\r\n")
        if b" 101 " not in head.split(b"\r\n", 1)[0]:
            raise ApiError("ComfyUI didn't accept the websocket connection.")

    def _read_until(self, marker: bytes) -> bytes:
        while marker not in self.buf:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise ConnectionError("closed")
            self.buf += chunk
        head, self.buf = self.buf.split(marker, 1)
        return head

    def _read(self, n: int) -> bytes:
        while len(self.buf) < n:
            chunk = self.sock.recv(max(65536, n - len(self.buf)))
            if not chunk:
                raise ConnectionError("closed")
            self.buf += chunk
        out, self.buf = self.buf[:n], self.buf[n:]
        return out

    def _send(self, opcode: int, data: bytes = b""):
        mask = os.urandom(4)
        n = len(data)
        head = bytes([0x80 | opcode])
        head += bytes([0x80 | n]) if n < 126 else bytes([0x80 | 126]) + n.to_bytes(2, "big")
        self.sock.sendall(head + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(data)))

    def recv(self, timeout: float | None = None):
        """Returns (opcode, payload): 1 = text, 2 = binary; raises ConnectionError when closed."""
        self.sock.settimeout(timeout)
        message, first_op = b"", None
        while True:
            b1, b2 = self._read(2)
            op, fin = b1 & 0x0F, bool(b1 & 0x80)
            n = b2 & 0x7F
            if n == 126:
                n = int.from_bytes(self._read(2), "big")
            elif n == 127:
                n = int.from_bytes(self._read(8), "big")
            mask = self._read(4) if b2 & 0x80 else None
            data = self._read(n)
            if mask:
                data = bytes(b ^ mask[i % 4] for i, b in enumerate(data))
            if op == 8:
                raise ConnectionError("closed")
            if op == 9:
                self._send(10, data)
                continue
            if op == 10:
                continue
            if op != 0:
                first_op = op
            message += data
            if fin:
                return first_op or 1, message

    def close(self):
        try:
            self._send(8)
        except OSError:
            pass
        try:
            self.sock.close()
        except OSError:
            pass


def comfy_run(base: str, workflow: dict, cancelled=lambda: False, on_preview=None, on_progress=None) -> list[bytes]:
    """Queues the workflow, streams previews over the websocket, returns the saved image(s)."""
    import uuid
    client_id = uuid.uuid4().hex
    ws = None
    try:
        ws = MiniWebSocket(_comfy_url(base).replace("http", "ws", 1) + f"/ws?clientId={client_id}")
    except (ApiError, OSError, ConnectionError):
        ws = None          # previews are a bonus; fall back to polling
    try:
        res = comfy_request(base, "/prompt", {"prompt": workflow, "client_id": client_id})
        pid = res.get("prompt_id")
        if not pid:
            raise ApiError(f"ComfyUI didn't queue the job: {res}")
        steps_total = int(workflow.get("7", {}).get("inputs", {}).get("steps", 0)) or 1
        step = 0
        deadline = time.time() + 1800
        while time.time() < deadline:
            if cancelled():
                try:
                    comfy_request(base, "/interrupt", {}, timeout=5)
                except ApiError:
                    pass
                return []
            if ws is not None:
                try:
                    op, data = ws.recv(timeout=1.0)
                except (TimeoutError, OSError) as e:
                    if isinstance(e, ConnectionError):
                        ws = None
                    op, data = None, None
                if op == 2 and len(data) > 8 and on_preview:
                    if int.from_bytes(data[:4], "big") == 1:            # PREVIEW_IMAGE
                        on_preview(data[8:], max(step, 1), steps_total)
                    continue
                if op == 1:
                    try:
                        msg = json.loads(data.decode("utf-8"))
                    except ValueError:
                        continue
                    kind, d = msg.get("type"), msg.get("data") or {}
                    if d.get("prompt_id") not in (None, pid):
                        continue
                    if kind == "progress":
                        step, steps_total = int(d.get("value", step)), int(d.get("max", steps_total)) or steps_total
                        if on_progress:
                            on_progress(step, steps_total)
                    elif kind == "execution_error":
                        raise ApiError(f"ComfyUI: {d.get('exception_message') or 'the job failed'}".strip())
                    elif kind == "execution_interrupted":
                        return []
                    elif kind in ("executing", "execution_success") and (kind == "execution_success" or d.get("node") is None):
                        break
                    continue
            else:
                time.sleep(1.0)
            hist = comfy_request(base, f"/history/{pid}", timeout=15)
            entry = hist.get(pid) if isinstance(hist, dict) else None
            if entry and (entry.get("status", {}).get("completed") or entry.get("outputs")):
                break
            if entry and entry.get("status", {}).get("status_str") == "error":
                raise ApiError("ComfyUI reported an error running the job (see its console).")
        hist = comfy_request(base, f"/history/{pid}", timeout=30).get(pid) or {}
        out = []
        for node_out in (hist.get("outputs") or {}).values():
            for im in node_out.get("images", []):
                if im.get("type", "output") != "output":
                    continue
                q = urllib.parse.urlencode({"filename": im["filename"], "subfolder": im.get("subfolder", ""),
                                            "type": im.get("type", "output")})
                out.append(comfy_request(base, f"/view?{q}", raw=True, timeout=120))
        if not out:
            raise ApiError("ComfyUI finished without returning an image.")
        return out
    finally:
        if ws is not None:
            ws.close()


# ----------------------------------------------------------------------------
# Civitai: find and download LoRAs for the local engine
# ----------------------------------------------------------------------------

CIVITAI_BASE = os.environ.get("CIVITAI_BASE", "https://civitai.com").rstrip("/")
CIVITAI_BASE_MODELS = ["Any", "Illustrious", "NoobAI", "Pony", "SDXL 1.0", "SD 1.5", "Flux.1 D"]


def _civitai_get(path: str, token: str = "") -> dict:
    headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(CIVITAI_BASE + path, headers=headers)
    try:
        ctx = ssl_context() if CIVITAI_BASE.startswith("https") else None
        with urllib.request.urlopen(req, timeout=30, context=ctx) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            raise ApiError("Civitai: that model wasn't found.") from None
        raise ApiError(f"Civitai: HTTP {e.code}") from None
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise ApiError(f"Couldn't reach Civitai: {getattr(e, 'reason', e)}") from None


def _civitai_item(model: dict, version: dict) -> dict | None:
    files = version.get("files") or []
    f = next((x for x in files if x.get("primary")), None) or next(
        (x for x in files if str(x.get("name", "")).endswith(".safetensors")), None) or (files[0] if files else None)
    if not f:
        return None
    imgs = [i for i in version.get("images", []) if i.get("url") and i.get("type", "image") == "image"]
    return {"model_id": model.get("id") or version.get("modelId"), "version_id": version.get("id"),
            "name": model.get("name") or (version.get("model") or {}).get("name") or "LoRA",
            "version": version.get("name", ""), "base": version.get("baseModel", ""),
            "triggers": [t.strip() for t in version.get("trainedWords") or [] if t and t.strip()],
            "file": f.get("name") or f"lora_{version.get('id')}.safetensors",
            "url": f.get("downloadUrl") or version.get("downloadUrl"), "size_kb": f.get("sizeKB") or 0,
            "image": imgs[0]["url"] if imgs else "", "nsfw": bool((model.get("nsfw") or False)),
            "downloads": (model.get("stats") or {}).get("downloadCount", 0),
            "page": f"https://civitai.com/models/{model.get('id') or version.get('modelId')}"}


def civitai_search(query: str, base_model: str = "Any", nsfw: bool = False, token: str = "") -> list[dict]:
    q = {"types": "LORA", "limit": 24, "sort": "Most Downloaded", "nsfw": "true" if nsfw else "false"}
    if query.strip():
        q["query"] = query.strip()
    if base_model and base_model != "Any":
        q["baseModels"] = base_model
    res = _civitai_get("/api/v1/models?" + urllib.parse.urlencode(q), token)
    out = []
    for m in res.get("items", []):
        versions = m.get("modelVersions") or []
        if versions:
            it = _civitai_item(m, versions[0])
            if it and (nsfw or not it["nsfw"]):
                out.append(it)
    return out


def civitai_lookup(ref: str, token: str = "") -> dict:
    """A Civitai link (…/models/123, …?modelVersionId=456) or a bare model id."""
    import re
    ref = ref.strip()
    m = re.search(r"modelVersionId=(\d+)", ref)
    if m:
        v = _civitai_get(f"/api/v1/model-versions/{m.group(1)}", token)
        it = _civitai_item(v.get("model") or {"id": v.get("modelId")}, v)
    else:
        m = re.search(r"models/(\d+)", ref) or re.fullmatch(r"(\d+)", ref)
        if not m:
            raise ApiError("Paste a Civitai model link (civitai.com/models/…) or its number.")
        mod = _civitai_get(f"/api/v1/models/{m.group(1)}", token)
        if mod.get("type") and mod["type"].upper() not in ("LORA", "LOCON", "DORA"):
            raise ApiError(f"That's a {mod['type']}, not a LoRA.")
        versions = mod.get("modelVersions") or []
        it = _civitai_item(mod, versions[0]) if versions else None
    if not it or not it.get("url"):
        raise ApiError("Civitai didn't list a downloadable file for that model.")
    return it


def civitai_download(item: dict, folder: str, token: str = "", progress=None, cancelled=lambda: False) -> Path:
    dest_dir = Path(folder).expanduser()
    if not dest_dir.is_dir():
        raise ApiError(f"The LoRA folder doesn't exist: {dest_dir}\nSet it in Settings → Local engine.")
    name = "".join(ch for ch in item["file"] if ch.isalnum() or ch in "._- ()").strip() or "lora.safetensors"
    dest = dest_dir / name
    if dest.exists():
        return dest
    url = item["url"]
    if token:
        url += ("&" if "?" in url else "?") + urllib.parse.urlencode({"token": token})
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    tmp = dest.with_name(dest.name + ".part")
    try:
        ctx = ssl_context() if url.startswith("https") else None
        with urllib.request.urlopen(req, timeout=120, context=ctx) as r, open(tmp, "wb") as fh:
            total = int(r.headers.get("Content-Length") or 0) or int(item.get("size_kb", 0) * 1024)
            done = 0
            while True:
                if cancelled():
                    raise ApiError("Download cancelled.")
                chunk = r.read(1 << 17)
                if not chunk:
                    break
                fh.write(chunk)
                done += len(chunk)
                if progress:
                    progress(done, total)
    except urllib.error.HTTPError as e:
        tmp.unlink(missing_ok=True)
        if e.code in (401, 403):
            raise ApiError("Civitai wants you signed in for this download. Add a Civitai API key in "
                           "Settings → Local engine (civitai.com → Account settings → API Keys).") from None
        raise ApiError(f"Civitai download failed: HTTP {e.code}") from None
    except (urllib.error.URLError, OSError) as e:
        tmp.unlink(missing_ok=True)
        raise ApiError(f"Civitai download failed: {getattr(e, 'reason', e)}") from None
    except ApiError:
        tmp.unlink(missing_ok=True)
        raise
    os.replace(tmp, dest)
    return dest


# ----------------------------------------------------------------------------
# Meshy: AI 3D models (image/text → 3D, retexture, remesh, rigging, animation)
# ----------------------------------------------------------------------------

MESHY_BASE = os.environ.get("MESHY_BASE", "https://api.meshy.ai").rstrip("/")

# kind → (create path, task path prefix used for GET/stream/DELETE)
MESHY_KINDS = {
    "image": ("/openapi/v1/image-to-3d", "/openapi/v1/image-to-3d"),
    "multi": ("/openapi/v1/multi-image-to-3d", "/openapi/v1/multi-image-to-3d"),
    "text": ("/openapi/v2/text-to-3d", "/openapi/v2/tasks"),
    "retexture": ("/openapi/v1/retexture", "/openapi/v1/retexture"),
    "remesh": ("/openapi/v1/remesh", "/openapi/v1/remesh"),
    "rig": ("/openapi/v1/rigging", "/openapi/v1/rigging"),
    "animate": ("/openapi/v1/animations", "/openapi/v1/animations"),
    "motion": ("/openapi/v1/text-to-motion", "/openapi/v1/text-to-motion"),
}
MESHY_KIND_NAMES = {"image": "Image to 3D", "multi": "Multi-image to 3D", "text": "Text to 3D",
                    "retexture": "Retexture", "remesh": "Remesh", "rig": "Rig", "animate": "Animation",
                    "motion": "Text to motion"}
MESHY_MODELS_IMAGE = ["latest", "meshy-7.1", "meshy-6", "meshy-6-lite", "meshy-t2.5", "meshy-t2"]
MESHY_MODELS_TEXT = ["latest", "meshy-7.5", "meshy-7.1", "meshy-6", "meshy-6-lite", "meshy-t3-preview",
                     "meshy-t2.5", "meshy-t2"]
MESHY_TEXTURE_MODELS = ["meshy-7", "meshy-n1", "meshy-6-lite"]
MESHY_RETEXTURE_MODELS = ["latest", "meshy-7", "meshy-n1", "meshy-6", "meshy-6-lite"]
MESHY_FORMATS = ["glb", "fbx", "obj", "usdz", "stl", "3mf"]
MESHY_REMESH_FORMATS = ["glb", "fbx", "obj", "usdz", "blend", "stl", "3mf"]
MESHY_SKELETONS = [("Meshy", "meshyrig"), ("Mixamo", "mixamo"), ("UE5 Mannequin", "ue5_mannequin"),
                   ("Unity Humanoid", "unity_humanoid")]


def meshy_error(status: int, body: bytes) -> str:
    msg = ""
    try:
        obj = json.loads(body.decode("utf-8", "replace"))
        if isinstance(obj, dict):
            msg = str(obj.get("message") or obj.get("error") or "")
    except ValueError:
        msg = body.decode("utf-8", "replace")[:300].strip()
    hints = {
        401: "Meshy rejected the API key. Check it in Settings → Meshy (meshy.ai → API, needs Pro or higher).",
        402: "Meshy says you're out of credits, or this needs a paid plan.",
        403: "Meshy refused this request for your plan.",
        404: "Meshy couldn't find that task — its files may have expired (Meshy keeps them 3 days).",
        429: "Meshy is rate-limiting you. Wait a moment and try again.",
    }
    parts = [f"Meshy: HTTP {status}"]
    if msg:
        parts.append(msg)
    if hints.get(status):
        parts.append(hints[status])
    return " — ".join(parts)


def meshy_request(method: str, path: str, key: str, body=None, timeout=60, raw=False):
    if not key:
        raise ApiError("Add your Meshy API key in Settings → Meshy first (meshy.ai → API; needs Pro or higher).")
    headers = {"User-Agent": USER_AGENT, "Accept": "application/json", "Authorization": f"Bearer {key}"}
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    url = MESHY_BASE + path
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        ctx = ssl_context() if url.startswith("https") else None
        with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
            got = r.read()
    except urllib.error.HTTPError as e:
        err = ApiError(meshy_error(e.code, e.read() or b""))
        err.status = e.code
        err.retry_after = e.headers.get("Retry-After") if e.headers else None
        raise err from None
    except (urllib.error.URLError, OSError) as e:
        raise ApiError(f"Couldn't reach Meshy: {getattr(e, 'reason', e)}") from None
    if raw:
        return got
    if not got.strip():
        return {}
    try:
        return json.loads(got.decode("utf-8"))
    except ValueError:
        raise ApiError("Meshy returned an unexpected (non-JSON) response.") from None


def meshy_balance(key: str) -> dict:
    return meshy_request("GET", "/openapi/v1/balance", key)


def meshy_create(kind: str, body: dict, key: str) -> str:
    res = meshy_request("POST", MESHY_KINDS[kind][0], key, body, timeout=120)
    tid = res.get("result") if isinstance(res, dict) else None
    if not tid:
        raise ApiError("Meshy didn't return a task id.")
    return str(tid)


def meshy_get(kind: str, task_id: str, key: str) -> dict:
    return meshy_request("GET", f"{MESHY_KINDS[kind][1]}/{task_id}", key)


def meshy_delete(kind: str, task_id: str, key: str):
    meshy_request("DELETE", f"{MESHY_KINDS[kind][1]}/{task_id}", key)


def meshy_list(kind: str, key: str, page=1, size=20) -> list[dict]:
    q = {"page_num": page, "page_size": size, "sort_by": "-created_at"}
    if kind == "text":
        q["type"] = "text-to-3d"
    res = meshy_request("GET", f"{MESHY_KINDS[kind][1]}?{urllib.parse.urlencode(q)}", key)
    return _meshy_items(res)


def _meshy_items(res) -> list[dict]:
    if isinstance(res, list):
        return res
    if isinstance(res, dict):
        for k in ("result", "data", "items", "tasks"):
            if isinstance(res.get(k), list):
                return res[k]
    return []


def meshy_animation_library(key: str, search="", category="") -> list[dict]:
    q = {k: v for k, v in (("search", search), ("category", category)) if v}
    path = "/openapi/v1/animations/library" + ("?" + urllib.parse.urlencode(q) if q else "")
    return _meshy_items(meshy_request("GET", path, key))


MESHY_DONE = ("SUCCEEDED", "FAILED", "CANCELED", "EXPIRED")
MESHY_POLL = float(os.environ.get("MESHY_POLL", "3"))


def meshy_wait(kind: str, task_id: str, key: str, on_update=None, cancelled=lambda: False,
               interval=None, timeout=60 * 60) -> dict:
    """Polls a task until it finishes, honouring Retry-After. on_update(task) on every change."""
    start, last = time.monotonic(), None
    interval = interval or MESHY_POLL
    while True:
        if cancelled():
            raise ApiError("Stopped watching the task (it keeps running on Meshy).")
        try:
            task = meshy_get(kind, task_id, key)
        except ApiError as e:
            if getattr(e, "status", 0) == 429:
                try:
                    wait = float(getattr(e, "retry_after", None) or 10)
                except ValueError:
                    wait = 10.0
                _sleep_unless(wait, cancelled)
                continue
            raise
        sig = (task.get("status"), task.get("progress"))
        if on_update and sig != last:
            on_update(task)
        last = sig
        if task.get("status") in MESHY_DONE:
            return task
        if time.monotonic() - start > timeout:
            raise ApiError("Meshy is taking over an hour; check meshy.ai later.")
        _sleep_unless(interval, cancelled)


def _sleep_unless(seconds: float, cancelled):
    end = time.monotonic() + seconds
    while time.monotonic() < end and not cancelled():
        time.sleep(0.1)


def meshy_task_error(task: dict) -> str:
    err = task.get("task_error") or {}
    msg = err.get("message") if isinstance(err, dict) else str(err)
    return msg or f"Meshy task {task.get('status', 'failed').lower()}."


def meshy_task_files(kind: str, task: dict) -> dict:
    """name → URL of everything worth downloading from a finished task."""
    files = {}
    res = task.get("result") if isinstance(task.get("result"), dict) else {}
    if kind == "rig":
        if res.get("rigged_character_glb_url"):
            files["model.glb"] = res["rigged_character_glb_url"]
        if res.get("rigged_character_fbx_url"):
            files["model.fbx"] = res["rigged_character_fbx_url"]
        ba = res.get("basic_animations") if isinstance(res.get("basic_animations"), dict) else {}
        for k, v in ba.items():
            if isinstance(v, str) and v.startswith("http"):
                ext = "fbx" if "fbx" in k else "glb"
                stem = k.replace("_glb_url", "").replace("_fbx_url", "").replace("_url", "")
                files[f"{stem}.{ext}"] = v
    elif kind == "animate":
        for field, name in (("animation_glb_url", "model.glb"), ("animation_fbx_url", "model.fbx"),
                            ("processed_usdz_url", "model.usdz"), ("processed_armature_fbx_url", "armature.fbx"),
                            ("processed_animation_fps_fbx_url", "model_fps.fbx")):
            if res.get(field):
                files[name] = res[field]
    elif kind == "motion":
        if res.get("motion_url"):
            files[f"motion.{(res.get('motion_format') or 'fbx').lower()}"] = res["motion_url"]
    else:
        for fmt, url in (task.get("model_urls") or {}).items():
            if url and fmt in ("glb", "fbx", "obj", "mtl", "usdz", "stl", "3mf", "blend"):
                files[f"model.{fmt}"] = url
        for i, tex in enumerate(task.get("texture_urls") or []):
            if isinstance(tex, dict):
                for mapname, url in tex.items():
                    if url:
                        files[f"texture_{i}_{mapname}.png"] = url
    if task.get("thumbnail_url"):
        files["thumbnail.png"] = task["thumbnail_url"]
    return files


def meshy_fetch(url: str, timeout=300) -> bytes:
    if url.startswith("data:"):
        return base64.b64decode(url.split(",", 1)[1])
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        ctx = ssl_context() if url.startswith("https") else None
        with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
            return r.read()
    except urllib.error.HTTPError as e:
        raise ApiError(f"Couldn't download from Meshy: HTTP {e.code} (files expire after 3 days).") from None
    except (urllib.error.URLError, OSError) as e:
        raise ApiError(f"Couldn't download from Meshy: {getattr(e, 'reason', e)}") from None


def safe_name(text: str, fallback="model") -> str:
    out = "".join(ch if ch.isalnum() or ch in "-_ " else " " for ch in text).strip()
    out = "_".join(out.split())[:48]
    return out or fallback


class ModelLibrary:
    """Finished Meshy models kept on disk: <root>/<folder>/{info.json, model.glb, thumbnail.png, …}."""

    def __init__(self, root: Path):
        self.root = Path(root)

    def entries(self) -> list[dict]:
        out = []
        if not self.root.is_dir():
            return out
        for d in self.root.iterdir():
            info = d / "info.json"
            if info.is_file():
                try:
                    e = json.loads(info.read_text("utf-8"))
                except (OSError, ValueError):
                    continue
                e["dir"] = str(d)
                out.append(e)
        out.sort(key=lambda e: e.get("created", 0), reverse=True)
        return out

    def save(self, kind: str, task: dict, title: str, files: dict[str, bytes], extra: dict | None = None) -> dict:
        stamp = time.strftime("%Y%m%d-%H%M%S")
        d = self.root / f"{stamp}_{safe_name(title)}"
        n = 2
        while d.exists():
            d = self.root / f"{stamp}_{safe_name(title)}_{n}"
            n += 1
        d.mkdir(parents=True)
        for name, data in files.items():
            (d / name).write_bytes(data)
        entry = {"title": title, "kind": kind, "task_id": task.get("id", ""), "created": time.time(),
                 "expires": (task.get("expires_at") or 0) / 1000 if task.get("expires_at") else time.time() + 3 * 86400,
                 "credits": task.get("consumed_credits"), "files": sorted(files)}
        if extra:
            entry.update(extra)
        (d / "info.json").write_text(json.dumps(entry, indent=1), "utf-8")
        entry["dir"] = str(d)
        return entry

    @staticmethod
    def update(entry: dict, **changes):
        entry.update(changes)
        data = {k: v for k, v in entry.items() if k != "dir"}
        (Path(entry["dir"]) / "info.json").write_text(json.dumps(data, indent=1), "utf-8")

    @staticmethod
    def remove(entry: dict):
        d = Path(entry["dir"])
        for f in d.iterdir():
            f.unlink()
        d.rmdir()

    @staticmethod
    def task_alive(entry: dict) -> bool:
        """Meshy can chain from this task (input_task_id) only while its files haven't expired."""
        return bool(entry.get("task_id")) and time.time() < float(entry.get("expires") or 0) - 600


def meshy_run(kind: str, body: dict, key: str, library: ModelLibrary, title: str,
              on_update=None, cancelled=lambda: False, formats=("glb",), extra=None, task_id=None) -> dict:
    """Create (or resume) a task, wait for it, download its files into the library. Returns the entry."""
    if not task_id:
        task_id = meshy_create(kind, body, key)
        if on_update:
            on_update({"id": task_id, "status": "PENDING", "progress": 0})
    task = meshy_wait(kind, task_id, key, on_update, cancelled)
    if task.get("status") != "SUCCEEDED":
        raise ApiError(meshy_task_error(task))
    urls = meshy_task_files(kind, task)
    want = set(formats) | {"glb"}
    files = {}
    for name, url in urls.items():
        ext = name.rsplit(".", 1)[-1]
        keep = (name == "thumbnail.png" or name.startswith("texture_") or kind in ("rig", "animate", "motion")
                or ext in want or (ext == "mtl" and "obj" in want))
        if keep:
            if cancelled():
                raise ApiError("Stopped before the download finished (the model is still on Meshy for 3 days).")
            files[name] = meshy_fetch(url)
    if not files:
        raise ApiError("Meshy finished but didn't give any files to download.")
    return library.save(kind, task, title, files, extra)


def data_uri(data: bytes, mime: str) -> str:
    return f"data:{mime};base64," + base64.b64encode(data).decode("ascii")


def image_data_uri(data: bytes) -> str:
    """Meshy takes jpg/png/webp up to 20 MB; big PNGs are re-encoded as JPEG to keep uploads small."""
    mime = ("image/png" if data[:8] == b"\x89PNG\r\n\x1a\n" else "image/webp" if data[8:12] == b"WEBP"
            else "image/jpeg")
    if len(data) > 8 * 1024 * 1024:
        img = QImage()
        if img.loadFromData(data):
            buf = QBuffer()
            buf.open(QIODevice.WriteOnly)
            img.convertToFormat(QImage.Format_RGB888).save(buf, "JPG", 92)
            data, mime = bytes(buf.data()), "image/jpeg"
    return data_uri(data, mime)


def meshy_cost(kind: str, opts: dict) -> int:
    """Credits Meshy charges (per their pricing page), for showing before you press Go."""
    if kind in ("image", "multi", "text"):
        model = opts.get("ai_model", "latest")
        t3 = model == "meshy-t3-preview"
        if not opts.get("should_texture", True):
            c = 10 if t3 else 20
        elif opts.get("texture_resolution") == "8k":
            c = 25 if t3 else 35
        else:
            c = 20 if t3 else 30
        if opts.get("geometry_resolution") in ("2k", "4k"):
            c += 5
        if opts.get("add_low_poly"):
            c += 10
        return c
    if kind == "retexture":
        return 15 if opts.get("texture_resolution") == "8k" else 10
    if kind in ("remesh", "rig"):
        return 5
    if kind == "animate":
        return 3 * max(1, len(opts.get("action_ids") or [1]))
    if kind == "motion":
        return 10 if opts.get("mode", "prime") == "prime" else 3
    return 0


# ----------------------------------------------------------------------------
# KDE Connect: send images to your phone
# ----------------------------------------------------------------------------

def kdeconnect_cli() -> str | None:
    return shutil.which("kdeconnect-cli")


def kdeconnect_devices() -> list[tuple[str, str]]:
    """Paired devices that are reachable right now: [(id, name)]."""
    import subprocess
    cli = kdeconnect_cli()
    if not cli:
        raise ApiError("KDE Connect isn't installed on this computer (kdeconnect-cli wasn't found).")
    try:
        out = subprocess.run([cli, "-a", "--id-name-only"], capture_output=True, text=True, timeout=10,
                             env=child_env()).stdout
    except (OSError, subprocess.SubprocessError) as e:
        raise ApiError(f"KDE Connect didn't answer: {e}") from None
    devs = []
    for line in out.splitlines():
        if line.strip() and " " in line.strip():
            did, name = line.strip().split(" ", 1)
            devs.append((did, name))
    return devs


def kdeconnect_send(device_id: str, paths: list[str]) -> None:
    import subprocess
    cli = kdeconnect_cli()
    if not cli:
        raise ApiError("KDE Connect isn't installed on this computer.")
    for path in paths:
        r = subprocess.run([cli, "-d", device_id, "--share", path], capture_output=True, text=True, timeout=60,
                           env=child_env())
        if r.returncode != 0:
            raise ApiError(f"KDE Connect couldn't send {Path(path).name}: {(r.stderr or r.stdout).strip()}")


def share_temp_file(data: bytes, name: str) -> str:
    base = os.environ.get("XDG_CACHE_HOME") or str(Path.home() / ".cache")
    d = Path(base) / APP_ID / "outbox"
    d.mkdir(parents=True, exist_ok=True)
    path = d / f"{name}.{image_ext(data)}"
    path.write_bytes(data)
    return str(path)


def fetch_bytes(url: str, timeout=20) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    ctx = ssl_context() if url.startswith("https") else None
    with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
        return r.read()


# ----------------------------------------------------------------------------
# Workers
# ----------------------------------------------------------------------------

class CallWorker(QThread):
    """Runs a blocking function off the UI thread."""
    result = Signal(object)
    failed = Signal(str)

    def __init__(self, fn, *args):
        super().__init__()
        self.fn, self.args = fn, args

    def run(self):
        try:
            self.result.emit(self.fn(*self.args))
        except ApiError as e:
            self.failed.emit(str(e))
        except Exception as e:  # noqa: BLE001 — surface anything to the user
            self.failed.emit(f"{type(e).__name__}: {e}")


class ImageWorker(QThread):
    image = Signal(bytes, object, int)       # final image bytes, seed (can exceed 2^31), index
    preview = Signal(bytes, int, int, int)   # preview bytes, step, total steps, index
    progress = Signal(str)
    failed = Signal(str)

    # Errors that mean "streaming isn't available here", not "your request is bad".
    _NO_STREAM = ("HTTP 400", "HTTP 404", "HTTP 405", "HTTP 415", "HTTP 501")

    def __init__(self, token, payloads, live=True, refs=None):
        super().__init__()
        self.token, self.payloads, self.live, self.refs = token, payloads, live, refs
        self.cancelled = False
        self._uploaded = None
        self._refs_done: set[int] = set()

    def run(self):
        total = len(self.payloads)
        for i, payload in enumerate(self.payloads):
            if self.cancelled:
                return
            self.progress.emit(f"Generating image {i + 1} of {total}…")
            attempts = 0
            while True:
                try:
                    if payload.get("local"):
                        imgs = self._generate_local(payload, i)
                        break
                    if self.refs and i not in self._refs_done:
                        attach_references(payload, self.refs, self.token, self.progress.emit)
                        self._refs_done.add(i)
                        self.progress.emit(f"Generating image {i + 1} of {total}…")
                    imgs = self._generate(payload, i)
                    break
                except ApiError as e:
                    msg = str(e)
                    if self.live and any(msg.startswith(c) for c in self._NO_STREAM):
                        # Fall back to the normal endpoint for the rest of this batch.
                        self.live = False
                        self.progress.emit("Live preview isn't available for this request — "
                                           "generating without it…")
                        continue
                    # NovelAI only allows one concurrent generation; retry 429 a couple of times.
                    if "HTTP 429" in msg and attempts < 2 and not self.cancelled:
                        attempts += 1
                        self.progress.emit("Rate limited — retrying in a few seconds…")
                        time.sleep(4 * attempts)
                        continue
                    self.failed.emit(msg)
                    return
                except Exception as e:  # noqa: BLE001
                    if self.cancelled:
                        return
                    self.failed.emit(f"{type(e).__name__}: {e}")
                    return
            if imgs is None:   # cancelled mid-stream
                return
            for img in imgs:
                self.image.emit(img, payload["parameters"]["seed"], i)
            if i + 1 < total and not self.cancelled:
                time.sleep(1.0)  # be polite between sequential requests

    def _generate_local(self, payload, index):
        wf = payload["workflow"]
        if payload.get("base_png") is not None:
            if self._uploaded is None:
                self.progress.emit("Sending the base image to ComfyUI…")
                self._uploaded = comfy_upload(payload["url"], payload["base_png"])
            wf["5"]["inputs"]["image"] = self._uploaded
        total = len(self.payloads)
        label = f"Image {index + 1} of {total} · " if total > 1 else ""

        def prog(step, steps):
            self.progress.emit(f"{label}Local engine: step {step} / {steps}")
        imgs = comfy_run(payload["url"], wf, lambda: self.cancelled,
                         on_preview=lambda b, s, t: self.preview.emit(b, s, t, index), on_progress=prog)
        return imgs or None

    def _open(self, url, body, accept):
        """POST, switching base-image uploads to multipart if NovelAI rejects JSON."""
        has_image = bool(body.get("parameters", {}).get("image"))
        try:
            return open_request("POST", url, self.token, body, accept=accept, timeout=300,
                                multipart=has_image and UPLOAD["multipart"])
        except ApiError as e:
            if has_image and not UPLOAD["multipart"] and str(e).startswith(("HTTP 400", "HTTP 413", "HTTP 415")):
                resp = open_request("POST", url, self.token, body, accept=accept, timeout=300, multipart=True)
                UPLOAD["multipart"] = True
                return resp
            raise

    def _generate(self, payload, index):
        if not self.live:
            with self._open(f"{IMAGE_BASE}/ai/generate-image", payload,
                            "application/x-zip-compressed, image/png, */*") as resp:
                return extract_images(resp.read())
        body = json.loads(json.dumps(payload))
        body["parameters"]["stream"] = "sse"
        steps = int(payload["parameters"].get("steps", 0)) or 1
        finals: list[bytes] = []
        with self._open(f"{IMAGE_BASE}/ai/generate-image-stream", body, "text/event-stream") as resp:
            ctype = resp.headers.get("Content-Type", "")
            if "event-stream" not in ctype:
                return extract_images(resp.read())   # server answered without streaming
            for raw_line in resp:
                if self.cancelled:
                    return None
                line = raw_line.strip()
                if not line.startswith(b"data:"):
                    continue
                try:
                    ev = json.loads(line[5:].strip())
                except ValueError:
                    continue
                if not isinstance(ev, dict):
                    continue
                if ev.get("error") or ev.get("event_type") == "error":
                    err = ev.get("error") or ev.get("message") or "unknown error"
                    raise ApiError(f"NovelAI stopped the generation: {err}")
                kind = ev.get("event_type")
                data = ev.get("image")
                if not data:
                    continue
                try:
                    img = base64.b64decode(data)
                except ValueError:
                    continue
                if kind == "intermediate":
                    step = int(ev.get("step_ix", -1)) + 1
                    self.preview.emit(img, step, int(ev.get("steps") or steps), index)
                elif kind == "final":
                    finals.append(img)
        if not finals:
            raise ApiError("The stream ended before the finished image arrived. Try again, or turn "
                           "off Live preview.")
        return finals


class StreamWorker(QThread):
    """Streams an OpenAI-style SSE completion from NovelAI's text endpoint."""
    chunk = Signal(str)
    status = Signal(str)
    failed = Signal(str)

    def __init__(self, token, url, body, chat=False):
        super().__init__()
        self.token, self.url, self.body, self.chat = token, url, body, chat
        self.cancelled = False

    def run(self):
        got_any = False
        try:
            with open_request("POST", self.url, self.token, self.body,
                              accept="text/event-stream", timeout=300) as resp:
                ctype = resp.headers.get("Content-Type", "")
                if "event-stream" not in ctype:
                    # Server ignored stream=true: parse a normal response.
                    obj = json.loads(resp.read().decode("utf-8"))
                    text = self._extract(obj)
                    if text:
                        self.chunk.emit(text)
                    return
                thinking_shown = False
                for raw_line in resp:
                    if self.cancelled:
                        return
                    line = raw_line.decode("utf-8", "replace").strip()
                    if not line.startswith("data:"):
                        continue
                    data = line[5:].strip()
                    if data == "[DONE]":
                        break
                    try:
                        obj = json.loads(data)
                    except ValueError:
                        continue
                    if isinstance(obj, dict) and obj.get("error"):
                        err = obj["error"]
                        self.failed.emit(str(err.get("message", err) if isinstance(err, dict) else err))
                        return
                    if self.chat and not thinking_shown:
                        delta = (obj.get("choices") or [{}])[0].get("delta") or {}
                        if delta.get("reasoning_content") and not delta.get("content"):
                            self.status.emit("Model is thinking…")
                            thinking_shown = True
                    text = self._extract(obj)
                    if text:
                        got_any = True
                        self.chunk.emit(text)
        except ApiError as e:
            self.failed.emit(str(e))
        except Exception as e:  # noqa: BLE001
            if not self.cancelled:
                self.failed.emit(f"{type(e).__name__}: {e}")
        finally:
            if not got_any and not self.cancelled:
                self.status.emit("Finished (no text returned).")

    def _extract(self, obj) -> str:
        try:
            choice = (obj.get("choices") or [{}])[0]
        except AttributeError:
            return ""
        if self.chat:
            delta = choice.get("delta") or choice.get("message") or {}
            return delta.get("content") or ""
        return choice.get("text") or ""


# ----------------------------------------------------------------------------
# Small widgets
# ----------------------------------------------------------------------------

# ----------------------------------------------------------------------------
# Themes
# ----------------------------------------------------------------------------

THEMES = {
    "green": {"name": "Phosphor green (retro)", "retro": True,
              "bg": "#020904", "panel": "#06120a", "field": "#010603", "text": "#5dff8f",
              "bright": "#c8ffd9", "dim": "#2d8f52", "faint": "#12402a", "accent": "#5dff8f",
              "ai": "#c8ffd9", "bad": "#ff6f6f"},
    "amber": {"name": "Amber (retro)", "retro": True,
              "bg": "#0a0500", "panel": "#140b02", "field": "#060300", "text": "#ffb33d",
              "bright": "#ffe2ad", "dim": "#a1661a", "faint": "#432a08", "accent": "#ffb33d",
              "ai": "#ffe2ad", "bad": "#ff6f6f"},
    "modern": {"name": "Modern dark", "retro": False,
               "bg": "#191a20", "panel": "#262833", "field": "#1e1f26", "text": "#e6e6ef",
               "bright": "#ffffff", "dim": "#8a8ca0", "faint": "#3a3c4a", "accent": "#7a5cff",
               "ai": "#c9a7ff", "bad": "#ff8a8a"},
    "light": {"name": "Light", "retro": False,
              "bg": "#efeff3", "panel": "#ffffff", "field": "#ffffff", "text": "#1d1d24",
              "bright": "#000000", "dim": "#6b6d7d", "faint": "#d0d0da", "accent": "#5b3fd6",
              "ai": "#5b2a9a", "bad": "#c62828"},
    "aero": {"name": "Frutiger Aero", "retro": False, "style": "aero",
             "bg": "#cfeeff", "panel": "#f3fbff", "field": "#ffffff", "text": "#0d3b5e",
             "bright": "#000000", "dim": "#4d7895", "faint": "#a8d4ee", "accent": "#1c97e6",
             "ai": "#24803a", "bad": "#d0312d", "goose": "#2b86cf", "beak": "#ffa726", "outfit": "leaf"},
    "aero_dark": {"name": "Frutiger Aero (dark)", "retro": False, "style": "aero", "dark": True,
                  "bg": "#04182c", "panel": "#0b2a45", "field": "#061a2f", "text": "#dcf2ff",
                  "bright": "#ffffff", "dim": "#7fb4d8", "faint": "#1d4a6f", "accent": "#38b6ff",
                  "ai": "#86f27a", "bad": "#ff6b6b", "goose": "#8fd8ff", "beak": "#ffa726", "outfit": "leaf"},
    "metro": {"name": "Frutiger Metro", "retro": False, "style": "metro",
              "bg": "#111111", "panel": "#1d1d1d", "field": "#262626", "text": "#ffffff",
              "bright": "#ffffff", "dim": "#9a9a9a", "faint": "#3a3a3a", "accent": "#e3008c",
              "ai": "#00b7ff", "bad": "#ff5c5c", "goose": "#ffffff", "beak": "#ff8c00", "outfit": "headphones"},
    "soviet": {"name": "Soviet", "retro": False, "style": "soviet",
               "bg": "#ece0c4", "panel": "#f5ebd3", "field": "#fbf5e6", "text": "#1c1410",
               "bright": "#000000", "dim": "#755a44", "faint": "#cbb48d", "accent": "#c4161c",
               "ai": "#a01010", "bad": "#c4161c", "goose": "#1c1410", "beak": "#e0a526", "outfit": "ushanka"},
    "vapor": {"name": "Vaporwave", "retro": False, "style": "vapor",
              "bg": "#1b0b33", "panel": "#2a1150", "field": "#13072a", "text": "#ff8ad8",
              "bright": "#fffb96", "dim": "#b967ff", "faint": "#4d2b80", "accent": "#01cdfe",
              "ai": "#05ffa1", "bad": "#ff5c7a", "goose": "#ff71ce", "beak": "#fffb96", "outfit": "shades"},
}
T = dict(THEMES["green"], key="green")      # the active theme
RETRO_BODY = "IBM Plex Mono"
RETRO_DISPLAY = "VT323"
_fonts_loaded = False


def resource_dir() -> Path:
    return Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent))


def load_fonts():
    """Registers the bundled retro fonts (OFL-licensed). Falls back to system monospace."""
    global _fonts_loaded, RETRO_BODY, RETRO_DISPLAY
    if _fonts_loaded:
        return
    _fonts_loaded = True
    from PySide6.QtGui import QFontDatabase
    found = set()
    for f in (resource_dir() / "fonts").glob("*.ttf"):
        fid = QFontDatabase.addApplicationFont(str(f))
        if fid >= 0:
            found.update(QFontDatabase.applicationFontFamilies(fid))
    mono = QFontDatabase.systemFont(QFontDatabase.FixedFont).family()
    if "IBM Plex Mono" not in found:
        RETRO_BODY = mono
    if "VT323" not in found:
        RETRO_DISPLAY = mono


def qc(key) -> QColor:
    return QColor(T[key])


def strip_style() -> str:
    a = T["accent"]
    radius = "0px" if T["retro"] else "6px"
    return (f"QListWidget::item {{ border: 2px solid transparent; border-radius: {radius}; padding: 2px; }}"
            f"QListWidget::item:selected {{ background: transparent; border: 2px solid {a}; }}"
            f"QListWidget::item:hover:!selected {{ border: 2px solid {T['faint']}; }}")


def arrow_images() -> dict:
    """Small triangle PNGs in the theme colour (QSS can't draw arrows itself)."""
    base = os.environ.get("XDG_CACHE_HOME") or str(Path.home() / ".cache")
    d = Path(base) / APP_ID
    d.mkdir(parents=True, exist_ok=True)
    out = {}
    for name, pts in (("down", [(1, 3), (11, 3), (6, 9)]), ("up", [(1, 9), (11, 9), (6, 3)])):
        path = d / f"arrow-{T['key']}-{name}.png"
        if not path.exists():
            pix = QPixmap(12, 12)
            pix.fill(Qt.transparent)
            p = QPainter(pix)
            p.setRenderHint(QPainter.Antialiasing, not T["retro"])
            p.setPen(Qt.NoPen)
            p.setBrush(qc("text"))
            from PySide6.QtGui import QPolygon
            from PySide6.QtCore import QPoint
            p.drawPolygon(QPolygon([QPoint(x, y) for x, y in pts]))
            p.end()
            pix.save(str(path), "PNG")
        out[name] = path.as_posix()
    return out


def retro_qss() -> str:
    c = T
    arrows = arrow_images()
    disp, body = RETRO_DISPLAY, RETRO_BODY
    return f"""
* {{ font-family: "{body}"; font-size: 13px; }}
QMainWindow, QDialog {{ background: {c['bg']}; }}
QWidget {{ color: {c['text']}; }}
QToolTip {{ background: {c['panel']}; color: {c['text']}; border: 1px solid {c['text']}; padding: 4px; }}
QTabWidget::pane {{ border: 1px solid {c['dim']}; top: -1px; background: {c['bg']}; }}
QTabBar::tab {{ font-family: "{disp}"; font-size: 22px; background: {c['bg']}; color: {c['dim']};
    border: 1px solid {c['faint']}; border-bottom: none; padding: 1px 16px; margin-right: 3px; }}
QTabBar::tab:selected {{ background: {c['text']}; color: {c['bg']}; border-color: {c['text']}; }}
QTabBar::tab:hover:!selected {{ color: {c['text']}; border-color: {c['dim']}; }}
QPlainTextEdit, QLineEdit, QTextBrowser, QSpinBox, QDoubleSpinBox, QComboBox, QListWidget, QScrollArea {{
    background: {c['field']}; border: 1px solid {c['faint']}; border-radius: 0px;
    selection-background-color: {c['text']}; selection-color: {c['bg']}; }}
QScrollArea {{ border: none; background: {c['bg']}; }}
QScrollArea > QWidget > QWidget {{ background: {c['bg']}; }}
QPlainTextEdit:focus, QLineEdit:focus, QSpinBox:focus, QDoubleSpinBox:focus, QComboBox:focus {{
    border: 1px solid {c['text']}; }}
QPlainTextEdit#storyEditor {{ font-size: 15px; padding: 6px; }}
QLineEdit, QSpinBox, QDoubleSpinBox, QComboBox {{ padding: 2px 4px; min-height: 20px; }}
QComboBox::drop-down {{ border-left: 1px solid {c['faint']}; width: 18px; }}
QComboBox::down-arrow {{ image: url("{arrows['down']}"); width: 12px; height: 12px; }}
QComboBox QAbstractItemView {{ background: {c['panel']}; border: 1px solid {c['text']};
    selection-background-color: {c['text']}; selection-color: {c['bg']}; outline: none; }}
QSpinBox::up-button, QDoubleSpinBox::up-button, QSpinBox::down-button, QDoubleSpinBox::down-button {{
    background: {c['panel']}; border-left: 1px solid {c['faint']}; width: 16px; }}
QSpinBox::up-arrow, QDoubleSpinBox::up-arrow {{ image: url("{arrows['up']}"); width: 10px; height: 10px; }}
QSpinBox::down-arrow, QDoubleSpinBox::down-arrow {{ image: url("{arrows['down']}"); width: 10px; height: 10px; }}
QPushButton, QToolButton {{ font-family: "{disp}"; font-size: 21px; background: {c['panel']}; color: {c['text']};
    border: 1px solid {c['dim']}; border-radius: 0px; padding: 1px 12px; }}
QToolButton {{ padding: 1px 6px; }}
QPushButton:hover, QToolButton:hover {{ background: {c['faint']}; border-color: {c['text']}; }}
QPushButton:pressed, QToolButton:pressed, QToolButton:checked {{ background: {c['text']}; color: {c['bg']}; }}
QPushButton:disabled, QToolButton:disabled {{ color: {c['faint']}; border-color: {c['faint']}; }}
QPushButton#generate {{ font-size: 25px; background: {c['text']}; color: {c['bg']}; border: 1px solid {c['text']}; }}
QPushButton#generate:hover {{ background: {c['bright']}; }}
QPushButton#generate:disabled {{ background: {c['faint']}; color: {c['dim']}; border-color: {c['dim']}; }}
QPushButton#generate[short="true"] {{ background: {c['bad']}; border-color: {c['bad']}; }}
QGroupBox {{ border: 1px dashed {c['dim']}; margin-top: 16px; padding: 10px 6px 6px 6px; }}
QGroupBox::title {{ subcontrol-origin: margin; left: 10px; padding: 0 4px; font-family: "{disp}";
    font-size: 20px; color: {c['text']}; background: {c['bg']}; }}
QGroupBox:disabled::title {{ color: {c['dim']}; }}
QLabel {{ background: transparent; }}
QLabel#heading {{ font-family: "{disp}"; font-size: 21px; color: {c['text']}; }}
QLabel#dim {{ color: {c['dim']}; }}
QCheckBox {{ spacing: 8px; }}
QCheckBox::indicator {{ width: 11px; height: 11px; border: 1px solid {c['dim']}; background: {c['field']}; }}
QCheckBox::indicator:checked {{ background: {c['text']}; border-color: {c['text']}; }}
QCheckBox::indicator:hover {{ border-color: {c['text']}; }}
QScrollBar:vertical {{ background: {c['bg']}; width: 11px; margin: 0; border-left: 1px solid {c['faint']}; }}
QScrollBar:horizontal {{ background: {c['bg']}; height: 11px; margin: 0; border-top: 1px solid {c['faint']}; }}
QScrollBar::handle {{ background: {c['faint']}; border: 1px solid {c['dim']}; min-height: 24px; min-width: 24px; }}
QScrollBar::handle:hover {{ background: {c['dim']}; }}
QScrollBar::add-line, QScrollBar::sub-line {{ width: 0; height: 0; }}
QScrollBar::add-page, QScrollBar::sub-page {{ background: none; }}
QProgressBar {{ border: 1px solid {c['dim']}; background: {c['field']}; text-align: center;
    font-family: "{disp}"; font-size: 19px; color: {c['bright']}; }}
QProgressBar::chunk {{ background: {c['faint']}; width: 9px; margin: 1px; }}
QMenuBar {{ background: {c['bg']}; border-bottom: 1px solid {c['faint']}; font-family: "{disp}"; font-size: 20px; }}
QMenuBar::item:selected {{ background: {c['text']}; color: {c['bg']}; }}
QMenu {{ background: {c['panel']}; border: 1px solid {c['dim']}; }}
QMenu::item {{ padding: 4px 20px; }}
QMenu::item:selected {{ background: {c['text']}; color: {c['bg']}; }}
QStatusBar {{ background: {c['panel']}; border-top: 1px solid {c['faint']}; }}
QStatusBar QLabel, QStatusBar {{ font-family: "{disp}"; font-size: 19px; }}
QSplitter::handle {{ background: {c['faint']}; width: 1px; }}
QMessageBox {{ background: {c['bg']}; }}
QListWidget#tagPopup {{ background: {c['panel']}; border: 1px solid {c['text']}; outline: none; }}
QSlider::groove:horizontal {{ height: 6px; background: {c['field']}; border: 1px solid {c['faint']}; }}
QSlider::sub-page:horizontal {{ background: {c['dim']}; border: 1px solid {c['faint']}; }}
QSlider::handle:horizontal {{ background: {c['text']}; width: 10px; margin: -6px 0; border: none; }}
QSlider::handle:horizontal:disabled {{ background: {c['faint']}; }}
QLabel#baseThumb {{ border: 1px dashed {c['dim']}; color: {c['dim']}; }}
QFrame#refRow {{ border: 1px solid {c['faint']}; }}
"""


def modern_qss() -> str:
    c = T
    return f"""
QPushButton#generate {{ font-weight: 700; }}
QPushButton#generate[short="true"] {{ color: {c['bad']}; }}
QLabel#heading {{ font-weight: 600; }}
QLabel#dim {{ color: {c['dim']}; }}
QPlainTextEdit#storyEditor {{ font-family: serif; font-size: 16px; }}
QListWidget#tagPopup {{ border: 1px solid {c['accent']}; border-radius: 6px; outline: none; }}
QLabel#baseThumb {{ border: 1px dashed {c['dim']}; border-radius: 6px; color: {c['dim']}; }}
QFrame#refRow {{ border: 1px solid {c['faint']}; border-radius: 6px; }}
"""


def themed_qss() -> str:
    """Extra styling for the Frutiger Aero, Frutiger Metro, Soviet and Vaporwave looks."""
    c, st = T, T.get("style")
    arrows = arrow_images()
    common = f"""
QComboBox::down-arrow {{ image: url("{arrows['down']}"); width: 12px; height: 12px; }}
QComboBox::drop-down {{ border: none; width: 20px; }}
QSpinBox::up-arrow, QDoubleSpinBox::up-arrow {{ image: url("{arrows['up']}"); width: 9px; height: 9px; }}
QSpinBox::down-arrow, QDoubleSpinBox::down-arrow {{ image: url("{arrows['down']}"); width: 9px; height: 9px; }}
QLabel#dim {{ color: {c['dim']}; }}
QFrame#refRow {{ border: 1px solid {c['faint']}; }}
QLabel#baseThumb {{ border: 1px dashed {c['dim']}; color: {c['dim']}; }}
"""
    if st == "aero" and c.get("dark"):
        return common + f"""
* {{ font-family: "Segoe UI", "Noto Sans", "Cantarell", sans-serif; font-size: 13px; }}
QMainWindow, QDialog {{ background: qlineargradient(x1:0, y1:0, x2:0.3, y2:1, stop:0 #021022, stop:0.45 #06325a, stop:0.8 #0a4a5e, stop:1 #0d5b3c); }}
QTabWidget::pane {{ border: 1px solid rgba(140,215,255,110); border-radius: 12px; top: -1px;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 rgba(20,60,100,215), stop:1 rgba(6,26,48,225)); }}
QTabBar::tab {{ padding: 6px 18px; margin-right: 4px; border: 1px solid rgba(130,200,245,120); border-bottom: none;
    border-top-left-radius: 10px; border-top-right-radius: 10px; color: {c['text']};
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #2b5a82, stop:0.5 #173f63, stop:0.51 #0e3050, stop:1 #164068); }}
QTabBar::tab:selected {{ color: #ffffff; border-color: #6fd0ff;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #7fd6ff, stop:0.5 #1f8fe0, stop:0.51 #0f74c4, stop:1 #39a8f5); }}
QPlainTextEdit, QLineEdit, QTextBrowser, QSpinBox, QDoubleSpinBox, QComboBox, QListWidget {{
    background: rgba(3,18,34,230); border: 1px solid #2d6a96; border-radius: 8px; padding: 3px; color: {c['text']};
    selection-background-color: #1f8fe0; }}
QPlainTextEdit:focus, QLineEdit:focus, QComboBox:focus {{ border: 1px solid #5cc8ff; }}
QComboBox QAbstractItemView {{ background: #071d33; color: {c['text']}; selection-background-color: #1f8fe0; }}
QScrollArea, QScrollArea > QWidget > QWidget {{ background: transparent; border: none; }}
QPushButton, QToolButton {{ color: #eaf7ff; border: 1px solid #3f8fc4; border-radius: 11px; padding: 4px 14px;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #4f86b0, stop:0.48 #23557e, stop:0.52 #123f66, stop:1 #1f5785); }}
QPushButton:hover, QToolButton:hover {{ border-color: #7fd6ff;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #66a3cf, stop:0.48 #2d6c9c, stop:0.52 #18507f, stop:1 #2a6fa3); }}
QPushButton:disabled, QToolButton:disabled {{ color: #4f7290; border-color: #1f4566; background: #0b2440; }}
QPushButton#generate {{ color: #ffffff; font-weight: 700; font-size: 15px; border: 1px solid #5ed14a; border-radius: 14px;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #9be67a, stop:0.48 #3fae2c, stop:0.52 #2a8f1c, stop:1 #57c63f); }}
QPushButton#generate:hover {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #b2f290, stop:0.48 #4cc236, stop:0.52 #34a223, stop:1 #6bd84f); }}
QPushButton#generate:disabled {{ color: #7d9c7d; border-color: #2f5a2f; background: #17331b; }}
QPushButton#generate[short="true"] {{ border-color: #ff6b6b; background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ff9a90, stop:0.5 #c0352b, stop:1 #e0574c); }}
QGroupBox {{ border: 1px solid rgba(140,215,255,90); border-radius: 12px; margin-top: 14px; padding: 10px 6px 6px 6px;
    background: rgba(120,200,255,22); }}
QGroupBox::title {{ subcontrol-origin: margin; left: 12px; padding: 0 4px; color: #8fdcff; font-weight: 600; }}
QLabel#heading {{ color: #8fdcff; font-weight: 600; font-size: 14px; }}
QProgressBar {{ border: 1px solid #2d6a96; border-radius: 8px; background: #061a2f; text-align: center; color: {c['text']}; }}
QProgressBar::chunk {{ border-radius: 7px; background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #9be67a, stop:0.5 #3fae2c, stop:1 #6bd84f); }}
QStatusBar {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #12406a, stop:1 #04182c); border-top: 1px solid #2d6a96; color: {c['text']}; }}
QMenuBar {{ background: transparent; color: {c['text']}; }}
QMenu {{ background: #071d33; color: {c['text']}; border: 1px solid #2d6a96; }}
QMenu::item:selected {{ background: #1f8fe0; color: #ffffff; }}
QSlider::groove:horizontal {{ height: 6px; border-radius: 3px; background: #0f3354; }}
QSlider::sub-page:horizontal {{ border-radius: 3px; background: #38b6ff; }}
QSlider::handle:horizontal {{ width: 16px; margin: -6px 0; border-radius: 8px; border: 1px solid #7fd6ff;
    background: qradialgradient(cx:0.4, cy:0.3, radius:0.8, stop:0 #ffffff, stop:1 #2a9df0); }}
QFrame#refRow {{ border: 1px solid #23577f; border-radius: 10px; background: rgba(120,200,255,26); }}
QToolTip {{ background: #0b2a45; color: {c['text']}; border: 1px solid #3f8fc4; }}
"""
    if st == "aero":
        return common + f"""
* {{ font-family: "Segoe UI", "Noto Sans", "Cantarell", sans-serif; font-size: 13px; }}
QMainWindow, QDialog {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #9fdcff, stop:0.55 #dff4ff, stop:1 #c8f0c8); }}
QTabWidget::pane {{ border: 1px solid #ffffff; border-radius: 12px; top: -1px;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 rgba(255,255,255,230), stop:1 rgba(235,248,255,215)); }}
QTabBar::tab {{ padding: 6px 18px; margin-right: 4px; border: 1px solid #8fcbef; border-bottom: none;
    border-top-left-radius: 10px; border-top-right-radius: 10px; color: {c['text']};
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ffffff, stop:0.5 #e4f4ff, stop:0.51 #cbe9fb, stop:1 #e9f7ff); }}
QTabBar::tab:selected {{ color: #ffffff; border-color: #1479c4;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #7fd0ff, stop:0.5 #2a9df0, stop:0.51 #1487dc, stop:1 #47b6ff); }}
QPlainTextEdit, QLineEdit, QTextBrowser, QSpinBox, QDoubleSpinBox, QComboBox, QListWidget {{
    background: #ffffff; border: 1px solid #9ccfee; border-radius: 8px; padding: 3px; color: {c['text']};
    selection-background-color: #4fb3f5; }}
QPlainTextEdit:focus, QLineEdit:focus, QComboBox:focus {{ border: 1px solid #1c97e6; }}
QScrollArea, QScrollArea > QWidget > QWidget {{ background: transparent; border: none; }}
QPushButton, QToolButton {{ color: {c['text']}; border: 1px solid #6fb7e3; border-radius: 11px; padding: 4px 14px;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ffffff, stop:0.48 #e3f3ff, stop:0.52 #c4e5fb, stop:1 #e8f7ff); }}
QPushButton:hover, QToolButton:hover {{ border-color: #1c97e6;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ffffff, stop:0.48 #d4efff, stop:0.52 #a9dcff, stop:1 #dff4ff); }}
QPushButton:disabled, QToolButton:disabled {{ color: #9bb7c9; border-color: #c4dff0; }}
QPushButton#generate {{ color: #ffffff; font-weight: 700; font-size: 15px; border: 1px solid #2f8f2f; border-radius: 14px;
    background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #b6f28a, stop:0.48 #5fcf3e, stop:0.52 #3fb424, stop:1 #7be25a); }}
QPushButton#generate:hover {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #cbff9f, stop:0.48 #74df52, stop:0.52 #4cc42f, stop:1 #8ef06c); }}
QPushButton#generate:disabled {{ color: #e8f5e8; border-color: #9ccc9c; background: #b9dcb9; }}
QPushButton#generate[short="true"] {{ border-color: #b22222; background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ffb0a8, stop:0.5 #e0453a, stop:1 #f07a70); }}
QGroupBox {{ border: 1px solid #ffffff; border-radius: 12px; margin-top: 14px; padding: 10px 6px 6px 6px;
    background: rgba(255,255,255,140); }}
QGroupBox::title {{ subcontrol-origin: margin; left: 12px; padding: 0 4px; color: #0f5f99; font-weight: 600; }}
QLabel#heading {{ color: #0f5f99; font-weight: 600; font-size: 14px; }}
QProgressBar {{ border: 1px solid #7dbde6; border-radius: 8px; background: #ffffff; text-align: center; color: {c['text']}; }}
QProgressBar::chunk {{ border-radius: 7px; background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #b6f28a, stop:0.5 #4ec22f, stop:1 #8ef06c); }}
QStatusBar {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ffffff, stop:1 #cfeaff); border-top: 1px solid #9ccfee; }}
QMenuBar {{ background: transparent; }}
QSlider::groove:horizontal {{ height: 6px; border-radius: 3px; background: #d5ecfa; }}
QSlider::sub-page:horizontal {{ border-radius: 3px; background: #4fb3f5; }}
QSlider::handle:horizontal {{ width: 16px; margin: -6px 0; border-radius: 8px; border: 1px solid #1c86d1;
    background: qradialgradient(cx:0.4, cy:0.3, radius:0.8, stop:0 #ffffff, stop:1 #6cc6ff); }}
QFrame#refRow {{ border: 1px solid #b6dcf2; border-radius: 10px; background: rgba(255,255,255,160); }}
"""
    if st == "metro":
        return common + f"""
* {{ font-family: "Segoe UI", "Open Sans", "Noto Sans", sans-serif; font-size: 13px; }}
QMainWindow, QDialog {{ background: {c['bg']}; }}
QTabWidget::pane {{ border: none; border-top: 1px solid {c['faint']}; }}
QTabBar::tab {{ background: transparent; color: #6f6f6f; font-size: 26px; font-weight: 300; padding: 2px 18px 6px 0; border: none; }}
QTabBar::tab:selected {{ color: #ffffff; }}
QTabBar::tab:hover:!selected {{ color: #bdbdbd; }}
QPlainTextEdit, QLineEdit, QTextBrowser, QSpinBox, QDoubleSpinBox, QComboBox, QListWidget {{
    background: {c['field']}; border: 2px solid {c['field']}; border-radius: 0; color: #ffffff; selection-background-color: {c['accent']}; }}
QPlainTextEdit:focus, QLineEdit:focus, QComboBox:focus, QSpinBox:focus, QDoubleSpinBox:focus {{ border: 2px solid {c['accent']}; background: #ffffff; color: #111111; }}
QPushButton, QToolButton {{ background: transparent; color: #ffffff; border: 2px solid #ffffff; border-radius: 0; padding: 3px 14px; }}
QPushButton:hover, QToolButton:hover {{ background: #333333; }}
QPushButton:pressed, QToolButton:pressed {{ background: #ffffff; color: #111111; }}
QPushButton:disabled, QToolButton:disabled {{ color: #555555; border-color: #444444; }}
QPushButton#generate {{ background: {c['accent']}; border: none; font-size: 16px; font-weight: 600; text-align: left; padding: 6px 14px; }}
QPushButton#generate:hover {{ background: #ff2aa9; }}
QPushButton#generate:disabled {{ background: #4a2a3d; color: #9a7a8d; }}
QPushButton#generate[short="true"] {{ background: #c50f1f; }}
QGroupBox {{ border: none; border-left: 4px solid {c['accent']}; margin-top: 22px; padding: 6px 4px 4px 10px; background: {c['panel']}; }}
QGroupBox::title {{ subcontrol-origin: margin; left: 0; padding: 0; color: #ffffff; font-size: 17px; font-weight: 300; }}
QLabel#heading {{ color: #ffffff; font-size: 17px; font-weight: 300; }}
QProgressBar {{ border: none; background: #2b2b2b; height: 6px; text-align: center; color: #ffffff; }}
QProgressBar::chunk {{ background: {c['accent']}; }}
QStatusBar {{ background: {c['accent']}; color: #ffffff; }}
QStatusBar QLabel {{ color: #ffffff; }}
QSlider::groove:horizontal {{ height: 4px; background: #444444; }}
QSlider::sub-page:horizontal {{ background: {c['accent']}; }}
QSlider::handle:horizontal {{ width: 10px; margin: -8px 0; background: #ffffff; }}
QCheckBox::indicator {{ width: 14px; height: 14px; border: 2px solid #ffffff; background: transparent; }}
QCheckBox::indicator:checked {{ background: {c['accent']}; border-color: {c['accent']}; }}
QMenu {{ background: #1d1d1d; border: 1px solid #3a3a3a; }}
QMenu::item:selected {{ background: {c['accent']}; }}
QScrollBar:vertical {{ background: transparent; width: 8px; }}
QScrollBar::handle:vertical {{ background: #555555; min-height: 24px; }}
QScrollBar::add-line, QScrollBar::sub-line {{ height: 0; width: 0; }}
"""
    if st == "soviet":
        return common + f"""
* {{ font-family: "DejaVu Sans Condensed", "Noto Sans", "Arial Narrow", sans-serif; font-size: 13px; }}
QMainWindow, QDialog {{ background: {c['bg']}; }}
QTabWidget::pane {{ border: 3px solid #1c1410; top: -3px; background: {c['bg']}; }}
QTabBar::tab {{ background: #1c1410; color: #ece0c4; font-weight: 900; font-size: 15px;
    padding: 5px 18px; margin-right: 4px; border: none; }}
QTabBar::tab:selected {{ background: #c4161c; color: #fff3d6; }}
QTabBar::tab:hover:!selected {{ background: #4a1210; }}
QPlainTextEdit, QLineEdit, QTextBrowser, QSpinBox, QDoubleSpinBox, QComboBox, QListWidget {{
    background: {c['field']}; border: 2px solid #1c1410; border-radius: 0; color: #1c1410;
    selection-background-color: #c4161c; selection-color: #fff3d6; }}
QPlainTextEdit:focus, QLineEdit:focus, QComboBox:focus {{ border: 2px solid #c4161c; }}
QPushButton, QToolButton {{ background: #1c1410; color: #ece0c4; border: none; border-radius: 0; padding: 4px 14px;
    font-weight: 800; }}
QPushButton:hover, QToolButton:hover {{ background: #c4161c; color: #fff3d6; }}
QPushButton:disabled, QToolButton:disabled {{ background: #b8a585; color: #ece0c4; }}
QPushButton#generate {{ background: #c4161c; color: #fff3d6; font-size: 17px; font-weight: 900;
    border-bottom: 4px solid #7a0c10; }}
QPushButton#generate:hover {{ background: #de2027; }}
QPushButton#generate:disabled {{ background: #9a6a5a; border-bottom-color: #6a4a3a; }}
QPushButton#generate[short="true"] {{ background: #1c1410; }}
QGroupBox {{ border: 2px solid #1c1410; margin-top: 18px; padding: 12px 6px 6px 6px; }}
QGroupBox::title {{ subcontrol-origin: margin; left: 8px; padding: 1px 8px; background: #c4161c; color: #fff3d6;
    font-weight: 900; }}
QLabel#heading {{ color: #c4161c; font-weight: 900; }}
QProgressBar {{ border: 2px solid #1c1410; background: {c['field']}; text-align: center; color: #1c1410; font-weight: 800; }}
QProgressBar::chunk {{ background: #c4161c; }}
QStatusBar {{ background: #1c1410; color: #ece0c4; }}
QStatusBar QLabel {{ color: #ece0c4; font-weight: 700; }}
QMenuBar {{ background: #c4161c; color: #fff3d6; font-weight: 800; }}
QMenuBar::item:selected {{ background: #1c1410; }}
QSlider::groove:horizontal {{ height: 6px; background: #cbb48d; }}
QSlider::sub-page:horizontal {{ background: #c4161c; }}
QSlider::handle:horizontal {{ width: 10px; margin: -6px 0; background: #1c1410; }}
QCheckBox::indicator {{ width: 13px; height: 13px; border: 2px solid #1c1410; background: {c['field']}; }}
QCheckBox::indicator:checked {{ background: #c4161c; }}
QFrame#refRow {{ border: 2px solid #1c1410; }}
"""
    if st == "vapor":
        return common + f"""
* {{ font-family: "{RETRO_BODY}", monospace; font-size: 13px; }}
QMainWindow, QDialog {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #1b0b33, stop:0.6 #3a0d5c, stop:1 #7a1f6e); }}
QTabWidget::pane {{ border: 1px solid #ff71ce; top: -1px; background: rgba(19,7,42,200); }}
QTabBar::tab {{ font-family: "{RETRO_DISPLAY}"; font-size: 22px; color: #b967ff; background: transparent; padding: 2px 16px;
    border: 1px solid transparent; }}
QTabBar::tab:selected {{ color: #13072a; border: none;
    background: qlineargradient(x1:0, y1:0, x2:1, y2:0, stop:0 #ff71ce, stop:1 #01cdfe); }}
QPlainTextEdit, QLineEdit, QTextBrowser, QSpinBox, QDoubleSpinBox, QComboBox, QListWidget {{
    background: rgba(19,7,42,230); border: 1px solid #b967ff; border-radius: 0; color: #ffd6f3;
    selection-background-color: #01cdfe; selection-color: #13072a; }}
QPlainTextEdit:focus, QLineEdit:focus, QComboBox:focus {{ border: 1px solid #01cdfe; }}
QScrollArea, QScrollArea > QWidget > QWidget {{ background: transparent; border: none; }}
QPushButton, QToolButton {{ font-family: "{RETRO_DISPLAY}"; font-size: 20px; color: #01cdfe; background: rgba(42,17,80,220);
    border: 1px solid #01cdfe; border-radius: 0; padding: 1px 12px; }}
QPushButton:hover, QToolButton:hover {{ color: #fffb96; border-color: #fffb96; }}
QPushButton:disabled, QToolButton:disabled {{ color: #5a3a8a; border-color: #4d2b80; }}
QPushButton#generate {{ font-size: 24px; color: #13072a; border: none;
    background: qlineargradient(x1:0, y1:0, x2:1, y2:0, stop:0 #ff71ce, stop:0.5 #b967ff, stop:1 #01cdfe); }}
QPushButton#generate:hover {{ background: qlineargradient(x1:0, y1:0, x2:1, y2:0, stop:0 #ff9ade, stop:0.5 #cf8fff, stop:1 #5ee3ff); }}
QPushButton#generate:disabled {{ background: #4d2b80; color: #8a6ab8; }}
QPushButton#generate[short="true"] {{ background: #ff5c7a; }}
QGroupBox {{ border: 1px solid #b967ff; margin-top: 16px; padding: 10px 6px 6px 6px; background: rgba(42,17,80,120); }}
QGroupBox::title {{ subcontrol-origin: margin; left: 10px; padding: 0 6px; color: #fffb96; font-family: "{RETRO_DISPLAY}"; font-size: 20px; }}
QLabel#heading {{ color: #01cdfe; font-family: "{RETRO_DISPLAY}"; font-size: 20px; }}
QProgressBar {{ border: 1px solid #ff71ce; background: #13072a; text-align: center; color: #fffb96; }}
QProgressBar::chunk {{ background: qlineargradient(x1:0, y1:0, x2:1, y2:0, stop:0 #ff71ce, stop:1 #01cdfe); }}
QStatusBar {{ background: qlineargradient(x1:0, y1:0, x2:1, y2:0, stop:0 #2a1150, stop:1 #4a1460); border-top: 1px solid #ff71ce; }}
QSlider::groove:horizontal {{ height: 4px; background: #4d2b80; }}
QSlider::sub-page:horizontal {{ background: qlineargradient(x1:0, y1:0, x2:1, y2:0, stop:0 #ff71ce, stop:1 #01cdfe); }}
QSlider::handle:horizontal {{ width: 10px; margin: -6px 0; background: #fffb96; }}
QCheckBox::indicator {{ width: 12px; height: 12px; border: 1px solid #ff71ce; background: #13072a; }}
QCheckBox::indicator:checked {{ background: #01cdfe; }}
QMenu {{ background: #2a1150; border: 1px solid #ff71ce; }}
QMenu::item:selected {{ background: #ff71ce; color: #13072a; }}
"""
    return ""


class RetroStyle(QProxyStyle):
    """Fusion, plus a chunky block text cursor in the retro themes."""

    def pixelMetric(self, metric, option=None, widget=None):
        if metric == QStyle.PM_TextCursorWidth and T.get("retro"):
            return 8
        return super().pixelMetric(metric, option, widget)


class ScanlineOverlay(QWidget):
    """Faint CRT scanlines and a vignette over the whole window (retro themes).
    Transparent to the mouse; leaves the image viewer clean unless asked not to."""

    def __init__(self, parent, exclude_fn=None):
        super().__init__(parent)
        self.setAttribute(Qt.WA_TransparentForMouseEvents)
        self.setAttribute(Qt.WA_NoSystemBackground)
        self.exclude_fn = exclude_fn
        self._tile = None
        parent.installEventFilter(self)

    def eventFilter(self, obj, ev):
        if ev.type() == ev.Type.Resize:
            self.setGeometry(obj.rect())
            self.raise_()
        return False

    def paintEvent(self, _e):
        if self._tile is None:
            self._tile = QPixmap(4, 3)
            self._tile.fill(Qt.transparent)
            tp = QPainter(self._tile)
            tp.fillRect(0, 2, 4, 1, QColor(0, 0, 0, 70))
            tp.end()
        p = QPainter(self)
        r = self.rect()
        ex = self.exclude_fn() if self.exclude_fn else None
        if ex is not None and not ex.isNull():
            from PySide6.QtGui import QRegion
            p.setClipRegion(QRegion(r).subtracted(QRegion(ex)))
        p.fillRect(r, QBrush(self._tile))
        p.setClipping(False)
        g = QRadialGradient(r.center(), max(r.width(), r.height()) * 0.75)
        g.setColorAt(0.6, QColor(0, 0, 0, 0))
        g.setColorAt(1.0, QColor(0, 0, 0, 90))
        p.fillRect(r, g)
        p.end()


class TerminalCursor(QLabel):
    """Blinking block cursor for the status bar."""

    def __init__(self):
        super().__init__("█")
        self._t = QTimer(self, interval=530, timeout=self._blink)
        self._t.start()
        self._on = True

    def _blink(self):
        self._on = not self._on
        self.setStyleSheet("" if self._on else "color: transparent;")


VIEWER_HINT = ("Your images will appear here.\n\nWrite a prompt and press Generate (Ctrl+Enter).\n\n"
               "Scroll to zoom · drag to move · double-click for 100%")
STITCH_HINT = ("Your stitched image will appear here.\n\nRight-click images on the Images tab → Send to Stitch,\n"
               "or add files on the left.")


class ZoomView(QGraphicsView):
    """Image viewer: fits to the window by default; wheel to zoom at the cursor,
    drag to pan, double-click to toggle between fit and 100%."""
    zoomChanged = Signal(float)
    MIN_ZOOM, MAX_ZOOM = 0.05, 16.0

    def __init__(self, hint: str = VIEWER_HINT):
        super().__init__()
        self.hint = hint
        self.setScene(QGraphicsScene(self))
        self.item = QGraphicsPixmapItem()
        self.item.setTransformationMode(Qt.SmoothTransformation)
        self.scene().addItem(self.item)
        self.placeholder = self.scene().addText(self.hint)
        self.placeholder.setDefaultTextColor(qc("dim"))
        self.goose = QGraphicsPixmapItem()
        self.scene().addItem(self.goose)
        self.goose_state = "idle"
        self.waiting = False
        self.wait_text = ""
        self._peck_frame = 0
        self._peck_timer = QTimer(self, interval=320, timeout=self._peck_tick)
        self.setRenderHints(QPainter.Antialiasing | QPainter.SmoothPixmapTransform)
        self.setTransformationAnchor(QGraphicsView.AnchorUnderMouse)
        self.setResizeAnchor(QGraphicsView.AnchorViewCenter)
        self.setDragMode(QGraphicsView.ScrollHandDrag)
        self.setFrameShape(QFrame.NoFrame)
        self.setMinimumSize(320, 320)
        self.fit_mode = True
        self.has_image = False
        self._fx_t = None
        self._fx_timer = QTimer(self, interval=16, timeout=self._fx_tick)
        self._noise_table = []
        self.restyle()

    def restyle(self):
        self.setBackgroundBrush(qc("field"))
        self.placeholder.setDefaultTextColor(qc("dim"))
        f = QFont(RETRO_DISPLAY if T["retro"] else self.font().family())
        f.setPixelSize(22 if T["retro"] else 14)
        self.placeholder.setFont(f)
        txt = self.hint
        self.placeholder.setPlainText(txt.upper() + "\n\n> _"
                                      if T["retro"] else txt)
        self.set_goose(self.goose_state)
        # colour table for static: black → theme phosphor (retro) or black → white
        tint = qc("bright") if T["retro"] else QColor("#ffffff")
        self._noise_table = [QColor(tint.red() * i // 255, tint.green() * i // 255,
                                    tint.blue() * i // 255).rgb() for i in range(256)]
        if not self.has_image:
            self.scene().setSceneRect(self._placeholder_rect())
        self.viewport().update()

    def set_goose(self, state: str):
        """The goose above the placeholder text: idle, work (waiting for the first image) or error."""
        self.goose_state = state
        size = 120
        shown = "peck" if self.waiting else state
        self.goose.setPixmap(goose_pixmap(shown, size, bg=T["field"], dpr=self.devicePixelRatioF(),
                                          frame=self._peck_frame))
        pr = self.placeholder.boundingRect()
        self.goose.setPos(pr.width() / 2 - size / 2, -size - 12)
        self.goose.setVisible(not self.has_image)
        if not self.has_image:
            self.scene().setSceneRect(self._placeholder_rect())
            self.centerOn(self._placeholder_rect().center())

    def set_waiting(self, on: bool, text: str = ""):
        """While waiting for the first preview (or with live preview off) the goose pecks at bread:
        in the middle of an empty viewer, or in a small corner badge over the last image."""
        self.wait_text = text
        if on != self.waiting:
            self.waiting = on
            self._peck_timer.start() if on else self._peck_timer.stop()
            self.set_goose(self.goose_state)
        self.viewport().update()

    def _peck_tick(self):
        self._peck_frame += 1
        if not self.has_image:
            self.set_goose(self.goose_state)
        self.viewport().update()

    def _placeholder_rect(self):
        return self.placeholder.sceneBoundingRect().united(self.goose.sceneBoundingRect())

    # ---- CRT static
    def play_static(self, duration=0.36):
        """A burst of analogue TV static with a rolling band and horizontal tearing."""
        self._fx_t0 = time.monotonic()
        self._fx_dur = duration
        self._fx_t = 0.0
        self._fx_timer.start()
        self.viewport().update()

    def _fx_tick(self):
        t = (time.monotonic() - self._fx_t0) / self._fx_dur
        if t >= 1.0:
            self._fx_timer.stop()
            self._fx_t = None
            self.item.setPos(0, 0)
        else:
            self._fx_t = t
            # horizontal hold wobble while the static is strong
            jitter = random.randint(-10, 10) * (1 - t) if t < 0.6 else 0
            self.item.setPos(jitter / max(self.zoom(), 0.01), 0)
        self.viewport().update()

    def drawForeground(self, painter, rect):
        if self.waiting and self.has_image:
            painter.save()
            painter.resetTransform()
            vr = self.viewport().rect()
            gsz = 64
            pix = goose_pixmap("peck", gsz, bg=T["panel"], dpr=self.devicePixelRatioF(), frame=self._peck_frame)
            w, h = gsz + 20 + (90 if self.wait_text else 0), gsz + 12
            x, y = vr.width() - w - 12, vr.height() - h - 12
            bg = qc("panel")
            bg.setAlpha(225)
            painter.setPen(qc("dim"))
            painter.setBrush(bg)
            painter.drawRoundedRect(x, y, w, h, 0 if T["retro"] else 10, 0 if T["retro"] else 10)
            painter.drawPixmap(x + 8, y + 6, pix)
            if self.wait_text:
                f = QFont(RETRO_DISPLAY if T["retro"] else self.font().family())
                f.setPixelSize(22 if T["retro"] else 14)
                painter.setFont(f)
                painter.setPen(qc("text"))
                painter.drawText(x + gsz + 14, y, w - gsz - 18, h, Qt.AlignVCenter | Qt.AlignLeft, self.wait_text)
            painter.restore()
        if self._fx_t is None:
            return
        t = self._fx_t
        painter.save()
        painter.resetTransform()
        painter.setRenderHint(QPainter.SmoothPixmapTransform, False)
        vr = self.viewport().rect()
        strength = 1.0 if t < 0.28 else max(0.0, 1 - (t - 0.28) / 0.72) ** 1.6
        # 1. snow: low-res random noise, blown up so it looks chunky like analogue static
        nw, nh = max(1, vr.width() // 3), max(1, vr.height() // 3)
        stride = (nw + 3) & ~3
        buf = os.urandom(stride * nh)
        img = QImage(buf, nw, nh, stride, QImage.Format_Indexed8)
        img.setColorTable(self._noise_table)
        painter.setOpacity(0.92 * strength)
        painter.drawImage(vr, img)
        painter.setOpacity(1.0)
        # 2. rolling dark band (vertical hold)
        band_h = vr.height() // 5
        y = int(((t * 1.7) % 1.0) * (vr.height() + band_h)) - band_h
        g = QLinearGradient(0, y, 0, y + band_h)
        g.setColorAt(0, QColor(0, 0, 0, 0))
        g.setColorAt(0.5, QColor(0, 0, 0, int(110 * strength)))
        g.setColorAt(1, QColor(0, 0, 0, 0))
        painter.fillRect(0, y, vr.width(), band_h, g)
        # 3. bright tearing lines
        line = qc("bright") if T["retro"] else QColor(255, 255, 255)
        for _ in range(4):
            line.setAlpha(int(random.randint(60, 170) * strength))
            ly = random.randrange(max(1, vr.height()))
            painter.fillRect(random.randint(-40, 0), ly, vr.width() + 40, random.randint(1, 5), line)
        # 4. a quick flash as the "channel" changes
        if t < 0.1:
            flash = qc("bright") if T["retro"] else QColor(255, 255, 255)
            flash.setAlpha(int(140 * (1 - t / 0.1)))
            painter.fillRect(vr, flash)
        painter.restore()

    # ---- content
    def set_image(self, pix: QPixmap, logical_size: tuple[int, int] | None = None):
        """Show pix. logical_size lets a low-res preview occupy the final image's size,
        so the zoom level doesn't jump when the full image arrives."""
        first = not self.has_image
        self.has_image = True
        self.placeholder.hide()
        self.goose.hide()
        self.item.setPixmap(pix)
        scale = 1.0
        if logical_size and pix.width() > 0:
            scale = logical_size[0] / pix.width()
        self.item.setScale(scale)
        rect = self.item.sceneBoundingRect()
        self.scene().setSceneRect(rect)
        if self.fit_mode or first:
            self.fit()
        else:
            self._update_sampling()

    def clear_image(self):
        self.has_image = False
        self.item.setPixmap(QPixmap())
        self.placeholder.show()
        self.goose.show()
        self.scene().setSceneRect(self._placeholder_rect())
        self.resetTransform()
        self.fit()

    # ---- zoom
    def zoom(self) -> float:
        return self.transform().m11()

    def fit(self):
        self.fit_mode = True
        if self.has_image:
            self.fitInView(self.item, Qt.KeepAspectRatio)
        else:
            self.centerOn(self._placeholder_rect().center())
        self._update_sampling()
        self.zoomChanged.emit(self.zoom())

    def set_zoom(self, z: float, anchor_under_mouse=False):
        if not self.has_image:
            return
        z = max(self.MIN_ZOOM, min(self.MAX_ZOOM, z))
        self.fit_mode = False
        old = self.transformationAnchor()
        if not anchor_under_mouse:
            self.setTransformationAnchor(QGraphicsView.AnchorViewCenter)
        self.setTransform(QTransform.fromScale(z, z))
        self.setTransformationAnchor(old)
        self._update_sampling()
        self.zoomChanged.emit(self.zoom())

    def zoom_by(self, factor: float, anchor_under_mouse=False):
        self.set_zoom(self.zoom() * factor, anchor_under_mouse)

    def actual_size(self):
        self.set_zoom(1.0)

    def _update_sampling(self):
        # Show crisp pixels when zoomed right in, smooth when zoomed out.
        z = self.zoom() * self.item.scale()
        self.item.setTransformationMode(Qt.FastTransformation if z >= 2 else Qt.SmoothTransformation)

    # ---- events
    def wheelEvent(self, e):
        if not self.has_image:
            return
        steps = e.angleDelta().y() / 120.0
        if steps:
            self.zoom_by(1.2 ** steps, anchor_under_mouse=True)

    def mouseDoubleClickEvent(self, e):
        if not self.has_image:
            return
        if self.fit_mode or abs(self.zoom() - 1.0) > 0.01:
            self.set_zoom(1.0, anchor_under_mouse=True)
        else:
            self.fit()

    def resizeEvent(self, e):
        super().resizeEvent(e)
        if self.fit_mode:
            self.fit()


def badge_icon(pix: QPixmap, count: int, size=96) -> QIcon:
    """Thumbnail with a "×N" badge, used for batch tiles in the history strip."""
    thumb = pix.scaled(size, size, Qt.KeepAspectRatio, Qt.SmoothTransformation)
    canvas = QPixmap(size, size)
    canvas.fill(Qt.transparent)
    p = QPainter(canvas)
    p.setRenderHint(QPainter.Antialiasing)
    x, y = (size - thumb.width()) // 2, (size - thumb.height()) // 2
    if count > 1:
        # stacked-cards look behind the thumbnail
        p.setPen(Qt.NoPen)
        stack = qc("accent")
        stack.setAlpha(90)
        p.setBrush(stack)
        p.drawRoundedRect(x + 5, y - 3, thumb.width() - 4, thumb.height(), 4, 4)
    p.drawPixmap(x, y + (2 if count > 1 else 0), thumb)
    if count > 1:
        f = QFont(RETRO_DISPLAY) if T["retro"] else QFont()
        f.setBold(not T["retro"])
        f.setPixelSize(18 if T["retro"] else 13)
        p.setFont(f)
        text = f"×{count}"
        w = p.fontMetrics().horizontalAdvance(text) + 10
        r = canvas.rect().adjusted(size - w - 3, size - 22, -3, -3)
        p.setBrush(qc("accent"))
        p.drawRoundedRect(r, 0 if T["retro"] else 8, 0 if T["retro"] else 8)
        p.setPen(qc("bg") if T["retro"] else QColor("white"))
        p.drawText(r, Qt.AlignCenter, text)
    p.end()
    return QIcon(canvas)


class TagDelegate(QStyledItemDelegate):
    """Row = tag on the left, how common it is on the right, plus a confidence bar."""

    def paint(self, p, opt, index):
        p.save()
        r = opt.rect
        selected = bool(opt.state & QStyle.State_Selected)
        if selected:
            p.fillRect(r, qc("text") if T["retro"] else qc("accent"))
        fg = qc("bg") if selected and T["retro"] else (QColor("white") if selected else qc("text"))
        dim = fg if selected else qc("dim")
        tag, count, conf = index.data(Qt.UserRole)
        # confidence bar along the left edge (NovelAI tags only)
        if conf is not None:
            bar_h = int((r.height() - 6) * max(0.15, min(1.0, conf)))
            p.fillRect(r.left() + 3, r.bottom() - 3 - bar_h, 3, bar_h, dim)
        p.setPen(fg)
        p.drawText(r.adjusted(12, 0, -70, 0), Qt.AlignVCenter | Qt.AlignLeft,
                   p.fontMetrics().elidedText(tag, Qt.ElideRight, r.width() - 86))
        p.setPen(dim)
        if count is not None:
            p.drawText(r.adjusted(0, 0, -8, 0), Qt.AlignVCenter | Qt.AlignRight, fmt_count(count))
        p.restore()

    def sizeHint(self, opt, index):
        return QSize(200, 24)


def fmt_count(n: int) -> str:
    if n >= 10000:
        return "10k+"
    if n >= 1000:
        return f"{n / 1000:.1f}k"
    return str(n)


# ----------------------------------------------------------------------------
# Tag browser: Danbooru's public tag list (NovelAI's image models use Danbooru-style tags)
# ----------------------------------------------------------------------------

DANBOORU_BASE = os.environ.get("DANBOORU_BASE", "https://danbooru.donmai.us").rstrip("/")
DANBOORU_CATS = {"general": 0, "artist": 1, "copyright": 3, "character": 4, "meta": 5}

# Starting points for "Art styles & mediums" (all real Danbooru tags).
STYLE_TAGS = [
    "anime coloring", "flat color", "cel shading", "realistic", "photorealistic", "semi-realistic", "sketch",
    "lineart", "monochrome", "greyscale", "limited palette", "pastel colors", "watercolor (medium)",
    "oil painting (medium)", "acrylic paint (medium)", "gouache (medium)", "colored pencil (medium)",
    "graphite (medium)", "ink (medium)", "marker (medium)", "pastel (medium)", "crayon (medium)",
    "traditional media", "painting (medium)", "impasto", "pixel art", "1980s (style)", "1990s (style)",
    "2000s (style)", "retro artstyle", "official art", "game cg", "chibi", "ukiyo-e", "art nouveau",
    "art deco", "pop art", "impressionism", "surreal", "cyberpunk", "steampunk", "dieselpunk", "atompunk",
    "gothic", "minimalism", "abstract", "pointillism", "halftone", "screentones", "manga", "comic",
    "western comics (style)", "cartoonized", "toon (style)", "faux traditional media", "faux figure",
    "papercraft", "paper cutout", "stained glass", "mosaic", "blueprint (medium)", "vaporwave", "synthwave",
    "glitch", "film grain", "chromatic aberration", "bloom", "depth of field", "lens flare", "bokeh",
    "backlighting", "rim lighting", "dramatic lighting", "high contrast", "muted color", "sepia",
]


def danbooru_tags(query: str = "", category: str | None = None, limit: int = 60) -> list[dict]:
    """Tags whose name contains the query, most used first: [{"tag", "count"}]. No account needed."""
    q = "_".join(query.strip().lower().split())
    params = {"search[order]": "count", "search[hide_empty]": "yes", "search[is_deprecated]": "no",
              "limit": str(limit)}
    if q:
        params["search[name_matches]"] = f"*{q}*" if "*" not in q else q
    if category is not None:
        params["search[category]"] = str(DANBOORU_CATS[category])
    url = f"{DANBOORU_BASE}/tags.json?" + urllib.parse.urlencode(params)
    req = urllib.request.Request(url, headers={"User-Agent": f"Geraet/{VERSION} (NovelAI client; tag lookup)",
                                               "Accept": "application/json"})
    try:
        ctx = ssl_context() if url.startswith("https") else None
        with urllib.request.urlopen(req, timeout=15, context=ctx) as r:
            items = json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raise ApiError(f"Danbooru: HTTP {e.code}" + (" — too many lookups, wait a moment." if e.code == 429 else "")) from None
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise ApiError(f"Couldn't reach Danbooru: {getattr(e, 'reason', e)}") from None
    out = []
    for t in items if isinstance(items, list) else []:
        name = str(t.get("name", "")).replace("_", " ")
        if not name:
            continue
        if t.get("category") == 1:
            name = "artist:" + name
        out.append({"tag": name, "count": int(t.get("post_count") or 0)})
    return out


def merged_tag_suggest(token: str, model: str, frag: str) -> list[dict]:
    """NovelAI's suggestions, topped up from Danbooru when NovelAI has few (and for artist: lookups)."""
    nai: list[dict] = []
    err = None
    if token:
        try:
            nai = suggest_tags(token, model, frag)
        except ApiError as e:
            err = e
    low = frag.strip().lower()
    want_artist = low.startswith("artist:")
    if len(nai) >= 6 and not want_artist:
        return nai
    try:
        q = low.removeprefix("artist:").strip()
        if len(q) < 2:
            return nai
        extra = danbooru_tags(q + "*", "artist" if want_artist else None, 12)
        if not want_artist:
            extra = [t for t in extra if not t["tag"].startswith("artist:")] + [t for t in extra if t["tag"].startswith("artist:")]
    except ApiError:
        if err and not nai:
            raise err
        return nai
    have = {t["tag"].lower() for t in nai}
    return nai + [t for t in extra if t["tag"].lower() not in have]


class TagBrowser(QDialog):
    """Browse art styles, mediums and artists (Danbooru's tag list) and add them to the prompt."""

    def __init__(self, tab: "ImageTab"):
        super().__init__(tab.win)
        self.tab = tab
        self.setWindowTitle("Tag browser")
        self.resize(560, 680)
        self.setWindowFlag(Qt.Tool, False)
        lay = QVBoxLayout(self)
        info = QLabel("NovelAI's image models understand Danbooru tags. The number is how many Danbooru images use "
                      "the tag: higher usually means the model knows it better. Double-click (or Add) to put a tag "
                      "in the prompt you were last typing in.")
        info.setWordWrap(True)
        info.setObjectName("dim")
        lay.addWidget(info)
        self.kind = QComboBox()
        for n, v in (("Art styles & mediums", "style"), ("Artists", "artist"), ("All tags", "all")):
            self.kind.addItem(n, v)
        self.search = QLineEdit()
        self.search.setPlaceholderText("Search anywhere in the name, e.g. watercolor, retro, ink…")
        row = QHBoxLayout()
        row.addWidget(self.kind)
        row.addWidget(self.search, 1)
        lay.addLayout(row)
        self.list = QListWidget()
        self.list.setItemDelegate(TagDelegate(self.list))
        self.list.setSelectionMode(QListWidget.ExtendedSelection)
        self.list.itemDoubleClicked.connect(lambda it: self.add([it]))
        lay.addWidget(self.list, 1)
        self.status = QLabel("")
        self.status.setObjectName("dim")
        lay.addWidget(self.status)
        brow = QHBoxLayout()
        self.more_btn = QPushButton("Load more")
        self.more_btn.clicked.connect(self.more)
        brow.addWidget(self.more_btn)
        brow.addStretch(1)
        add = QPushButton("Add to prompt")
        add.setObjectName("generate")
        add.clicked.connect(lambda: self.add(self.list.selectedItems()))
        brow.addWidget(add)
        close = QPushButton("Close")
        close.clicked.connect(self.close)
        brow.addWidget(close)
        lay.addLayout(brow)
        self.limit = 60
        self.seq = 0
        self._workers: list[QThread] = []
        self.timer = QTimer(self, singleShot=True, interval=350, timeout=self.load)
        self.search.textChanged.connect(lambda _t: (setattr(self, "limit", 60), self.timer.start()))
        self.kind.currentIndexChanged.connect(lambda _i: (setattr(self, "limit", 60), self.load()))
        self.load()

    def more(self):
        self.limit = min(1000, self.limit + 100)
        self.load()

    def load(self):
        kind = self.kind.currentData()
        q = self.search.text().strip()
        self.seq += 1
        seq = self.seq
        if kind == "style" and not q:
            self.show_tags([{"tag": t, "count": None} for t in STYLE_TAGS], note="Common styles and mediums — "
                           "search to find more, with how often each is used.")
            self.more_btn.setEnabled(False)
            return
        self.status.setText("Looking up…")
        cat = {"artist": "artist", "style": "general", "all": None}[kind]
        w = CallWorker(danbooru_tags, q, cat, self.limit)
        w.result.connect(lambda tags, seq=seq: seq == self.seq and self.show_tags(tags))
        w.failed.connect(lambda m, seq=seq: seq == self.seq and self.status.setText(m))
        w.finished.connect(lambda w=w: self._workers.remove(w) if w in self._workers else None)
        self._workers.append(w)
        w.start()

    def show_tags(self, tags, note=""):
        self.list.clear()
        for t in tags:
            it = QListWidgetItem(t["tag"])
            it.setData(Qt.UserRole, (t["tag"], t.get("count"), None))
            self.list.addItem(it)
        self.status.setText(note or (("1 tag" if len(tags) == 1 else f"{len(tags)} tags") + ("" if len(tags) < self.limit else " — Load more for the rest")
                                     if tags else "Nothing found. Try a shorter search."))
        self.more_btn.setEnabled(bool(tags) and len(tags) >= self.limit and self.limit < 1000)

    def add(self, items):
        tags = [it.text() for it in items]
        if not tags:
            return
        ed = TagCompleter.last_editor if TagCompleter.last_editor in self.tab.prompt_editors() else self.tab.prompt
        plain = isinstance(ed, QPlainTextEdit)
        text = ed.toPlainText() if plain else ed.text()
        pos = ed.textCursor().position() if plain else ed.cursorPosition()
        new, caret = insert_tags(text, pos, tags)
        if plain:
            ed.setPlainText(new)
            c = ed.textCursor()
            c.setPosition(caret)
            ed.setTextCursor(c)
        else:
            ed.setText(new)
            ed.setCursorPosition(caret)
        self.tab.win.flash(f"Added {', '.join(tags)}.")


def insert_tags(text: str, pos: int, tags: list[str]) -> tuple[str, int]:
    """Puts tags into a comma-separated prompt at pos, tidying the commas. Returns (text, caret)."""
    before, after = text[:pos].rstrip(), text[pos:].lstrip()
    ins = ", ".join(tags)
    if before and not before.endswith((",", "\n", "|")):
        ins = ", " + ins
    elif before:
        ins = " " + ins
    caret = len(before) + len(ins)
    if after and not after.startswith((",", "\n", "|")):
        ins += ", "
    elif after.startswith(","):
        pass
    new = before + ins + after
    return new, min(caret, len(new))


class TagCompleter(QObject):
    """NovelAI-style tag suggestions for a prompt box. As you type a tag, a list of
    matching tags pops up under the cursor; ↑/↓ to choose, Tab/Enter to insert, Esc to close."""
    SEPARATORS = ",\n|"
    STRIP = " \t{}[]()"
    last_editor = None      # the prompt box typed in most recently (the tag browser adds to it)

    def __init__(self, win: "MainWindow", editor, model_fn=None, source=None, host=None,
                  min_chars=2, on_error=None):
        """source: optional fn(fragment) -> [{"tag","count","confidence"}] (blocking; run off the
        UI thread). Without one, NovelAI's tag suggestions for model_fn() are used.
        host: the window the dropdown floats in (defaults to the main window)."""
        super().__init__(editor)
        self.win, self.editor, self.model_fn = win, editor, model_fn
        self.source, self.min_chars, self.on_error = source, min_chars, on_error
        self.host = host or win
        self.cache: dict[tuple, list] = {}
        self.seq = 0
        self.fallback_model: str | None = None
        self._suppress = False
        self._span = (0, 0)
        self._workers: list[QThread] = []
        self.timer = QTimer(self, singleShot=True, interval=200, timeout=self.query)
        self.popup = QListWidget(self.host)
        self.popup.setObjectName("tagPopup")
        self.popup.setFocusPolicy(Qt.NoFocus)
        self.popup.setItemDelegate(TagDelegate(self.popup))
        self.popup.setVerticalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        self.popup.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        self.popup.setMouseTracking(True)
        self.popup.itemClicked.connect(lambda it: self.accept(it))
        self.popup.hide()
        editor.destroyed.connect(self.popup.deleteLater)
        editor.installEventFilter(self)
        if isinstance(editor, QLineEdit):
            editor.textEdited.connect(self.on_edit)
        else:
            editor.textChanged.connect(self.on_edit)

    # ---- text helpers
    def _text_and_pos(self):
        if isinstance(self.editor, QLineEdit):
            return self.editor.text(), self.editor.cursorPosition()
        return self.editor.toPlainText(), self.editor.textCursor().position()

    def fragment(self):
        text, pos = self._text_and_pos()
        before = text[:pos]
        start = max(before.rfind(c) for c in self.SEPARATORS) + 1
        weight = before.rfind("::")   # V4+ weighting syntax, e.g. 1.2::tag::
        if weight >= 0 and weight + 2 > start:
            start = weight + 2
        while start < pos and text[start] in self.STRIP:
            start += 1
        end = pos
        while end < len(text) and text[end] not in self.SEPARATORS and text[end] not in "{}[]()":
            if text.startswith("::", end):
                break
            end += 1
        frag = text[start:pos]
        return frag, start, end

    # ---- flow
    def on_edit(self, *_):
        if self._suppress or not self.editor.hasFocus() or not self.win.cfg.get("tag_suggest", True):
            return
        frag, _s, _e = self.fragment()
        if len(frag.strip()) < self.min_chars or frag.strip().replace(".", "").isdigit():
            self.hide()
            return
        self.timer.start()

    def query(self):
        frag, start, end = self.fragment()
        frag = frag.strip()
        if len(frag) < self.min_chars:
            return self.hide()
        self._span = (start, end)
        if self.source is not None:
            key = ("custom", frag.lower())
            if key in self.cache:
                return self.show_tags(self.cache[key])
            self.seq += 1
            seq = self.seq
            w = CallWorker(self.source, frag)

            def ok_c(tags, seq=seq, key=key):
                self.cache[key] = tags
                if seq == self.seq:
                    self.show_tags(tags)
            w.result.connect(ok_c)
            w.failed.connect(lambda m: self.on_error(m) if self.on_error else None)
            w.finished.connect(lambda w=w: self._workers.remove(w) if w in self._workers else None)
            self._workers.append(w)
            w.start()
            return
        token = self.win.cfg.get("token", "").strip()
        if not token:
            return self.hide()
        model = self.fallback_model or self.model_fn() or "nai-diffusion-4-5-full"
        key = (model, frag.lower())
        if key in self.cache:
            return self.show_tags(self.cache[key])
        self.seq += 1
        seq = self.seq
        w = CallWorker(merged_tag_suggest, token, model, frag)

        def ok(tags, seq=seq, key=key):
            self.cache[key] = tags
            if seq == self.seq:
                self.show_tags(tags)

        def err(msg, seq=seq, model=model):
            # Some newer model ids may not have their own tag list yet: fall back to V4.5's.
            if self.fallback_model is None and model != "nai-diffusion-4-5-full" and "HTTP 4" in msg:
                self.fallback_model = "nai-diffusion-4-5-full"
                if seq == self.seq:
                    self.query()
        w.result.connect(ok)
        w.failed.connect(err)
        w.finished.connect(lambda w=w: self._workers.remove(w) if w in self._workers else None)
        self._workers.append(w)
        w.start()

    def show_tags(self, tags):
        frag, start, end = self.fragment()
        if (not tags or not self.editor.hasFocus() or not self.editor.isVisible()
                or len(frag.strip()) < self.min_chars):
            return self.hide()
        self._span = (start, end)
        self.popup.clear()
        for t in tags[:10]:
            it = QListWidgetItem(t["tag"])
            cnt = t.get("count")
            conf = t.get("confidence")
            it.setData(Qt.UserRole, (t["tag"], None if cnt is None else int(cnt),
                                     None if conf is None else float(conf)))
            self.popup.addItem(it)
        self.popup.setCurrentRow(0)
        self.place()
        self.popup.show()
        self.popup.raise_()

    def place(self):
        if isinstance(self.editor, QLineEdit):
            cr = self.editor.cursorRect()
        else:
            cr = self.editor.cursorRect()
            cr.translate(self.editor.viewport().pos())
        rows = self.popup.count()
        w, h = 340, rows * 24 + 4
        win = self.host
        pt = self.editor.mapTo(win, cr.bottomLeft())
        x = min(max(4, pt.x() - 8), win.width() - w - 4)
        y = pt.y() + 4
        if y + h > win.height() - 4:     # not enough room below: open above
            y = self.editor.mapTo(win, cr.topLeft()).y() - h - 4
        self.popup.setGeometry(x, max(4, y), w, h)

    def hide(self):
        self.timer.stop()
        self.popup.hide()

    def accept(self, item=None):
        item = item or self.popup.currentItem()
        if not item:
            return self.hide()
        tag = item.data(Qt.UserRole)[0]
        _frag, start, end = self.fragment()
        text, _pos = self._text_and_pos()
        rest = text[end:].lstrip(" ")
        insert = tag if rest.startswith((",", ")", "]", "}", ":")) else tag + ", "
        self._suppress = True
        if isinstance(self.editor, QLineEdit):
            new = text[:start] + insert + text[end:]
            self.editor.setText(new)
            self.editor.setCursorPosition(start + len(insert))
        else:
            cur = self.editor.textCursor()
            cur.setPosition(start)
            cur.setPosition(end, QTextCursor.KeepAnchor)
            cur.insertText(insert)
            self.editor.setTextCursor(cur)
        self._suppress = False
        self.hide()

    def eventFilter(self, obj, ev):
        t = ev.type()
        if t == ev.Type.FocusIn:
            TagCompleter.last_editor = self.editor
        if t == ev.Type.FocusOut:
            QTimer.singleShot(150, lambda: (not self.editor.hasFocus()) and self.hide())
        elif t == ev.Type.KeyPress and self.popup.isVisible():
            k = ev.key()
            if k == Qt.Key_Down:
                self.popup.setCurrentRow((self.popup.currentRow() + 1) % self.popup.count())
                return True
            if k == Qt.Key_Up:
                self.popup.setCurrentRow((self.popup.currentRow() - 1) % self.popup.count())
                return True
            if k in (Qt.Key_Tab, Qt.Key_Return, Qt.Key_Enter) and not (ev.modifiers() & Qt.ControlModifier):
                self.accept()
                return True
            if k == Qt.Key_Escape:
                self.hide()
                return True
            if k in (Qt.Key_Left, Qt.Key_Right, Qt.Key_Home, Qt.Key_End, Qt.Key_PageUp, Qt.Key_PageDown) \
                    or ev.modifiers() & Qt.ControlModifier:
                self.hide()
        return False


class CharacterRow(QWidget):
    def __init__(self, on_remove):
        super().__init__()
        lay = QHBoxLayout(self)
        lay.setContentsMargins(0, 0, 0, 0)
        self.prompt = QLineEdit()
        self.prompt.setPlaceholderText("Character prompt, e.g. girl, red hair, smiling")
        self.uc = QLineEdit()
        self.uc.setPlaceholderText("Character undesired (optional)")
        rm = QToolButton()
        rm.setText("✕")
        rm.setToolTip("Remove character")
        rm.clicked.connect(lambda: on_remove(self))
        lay.addWidget(self.prompt, 3)
        lay.addWidget(self.uc, 2)
        lay.addWidget(rm)


def _png_b64(img: QImage) -> str:
    buf = QBuffer()
    buf.open(QIODevice.WriteOnly)
    img.save(buf, "PNG")
    return base64.b64encode(bytes(buf.data())).decode("ascii")


def prepare_reference(data: bytes) -> dict:
    """The forms NovelAI wants: V4.5 Precise Reference letterboxed onto one of its canvases (black bars,
    nothing squashed); V5 Precise Reference scaled to cover its nearest aspect bucket and centre-cropped;
    Vibe Transfer as an RGB PNG no bigger than 1536 px."""
    img = QImage()
    if not img.loadFromData(data):
        raise ApiError("That file couldn't be read as an image.")
    img = img.convertToFormat(QImage.Format_RGB888)
    w, h = img.width(), img.height()
    cw, ch = min(PRECISE_CANVASES, key=lambda c: abs(c[0] / c[1] - w / h))
    scaled = img.scaled(cw, ch, Qt.KeepAspectRatio, Qt.SmoothTransformation)
    canvas = QImage(cw, ch, QImage.Format_RGB888)
    canvas.fill(QColor(0, 0, 0))
    p = QPainter(canvas)
    p.drawImage((cw - scaled.width()) // 2, (ch - scaled.height()) // 2, scaled)
    p.end()
    vibe = img if max(w, h) <= 1536 else img.scaled(1536, 1536, Qt.KeepAspectRatio, Qt.SmoothTransformation)
    target = math.log(w / h)
    bw, bh = min(V5_REF_BUCKETS, key=lambda b: abs(target - math.log(b[0] / b[1])))
    cover = img.scaled(bw, bh, Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation)
    bucket = cover.copy((cover.width() - bw) // 2, (cover.height() - bh) // 2, bw, bh)
    return {"precise": _png_b64(canvas), "v5": _png_b64(bucket), "vibe": _png_b64(vibe), "w": w, "h": h}


class RefRow(QFrame):
    """One reference image for Precise Reference or Vibe Transfer."""

    def __init__(self, data: bytes, source: str, on_remove, on_change):
        super().__init__()
        self.setObjectName("refRow")
        self.data, self.source = data, source
        self.prepared = prepare_reference(data)
        lay = QHBoxLayout(self)
        lay.setContentsMargins(4, 4, 4, 4)
        thumb = QLabel()
        pix = QPixmap()
        pix.loadFromData(data)
        thumb.setPixmap(pix.scaled(56, 56, Qt.KeepAspectRatio, Qt.SmoothTransformation))
        thumb.setFixedSize(58, 58)
        thumb.setAlignment(Qt.AlignCenter)
        thumb.setToolTip(f"{self.prepared['w']}×{self.prepared['h']} · {source}")
        lay.addWidget(thumb)
        form = QFormLayout()
        form.setContentsMargins(0, 0, 0, 0)
        self.kind = QComboBox()
        for name, key in REF_TYPES:
            self.kind.addItem(name, key)
        self.kind.setCurrentIndex(2)
        self.kind.setToolTip("Character copies who it is; Style copies how it's drawn; Outfit (V5) copies "
                             "the clothes. Combine several references to mix them.")
        self.kind.currentIndexChanged.connect(lambda *_: (self._sync(), on_change()))
        self.prefer = QCheckBox("Prefer same outfit")
        self.prefer.setToolTip("V5: keep the reference character's outfit. On by default for Character & Style.")
        self.prefer.toggled.connect(lambda *_: on_change())
        self._prefer_touched = False
        self.prefer.clicked.connect(lambda *_: setattr(self, "_prefer_touched", True))
        self.v5 = False
        self.strength = QDoubleSpinBox()
        self.second = QDoubleSpinBox()
        for sb in (self.strength, self.second):
            sb.setRange(0.0, 1.0)
            sb.setSingleStep(0.05)
            sb.setDecimals(2)
            sb.valueChanged.connect(on_change)
        self.kind_label, self.strength_label, self.second_label = QLabel("Type"), QLabel(), QLabel()
        form.addRow(self.kind_label, self.kind)
        form.addRow("", self.prefer)
        self._form = form
        form.addRow(self.strength_label, self.strength)
        form.addRow(self.second_label, self.second)
        lay.addLayout(form, 1)
        rm = QToolButton()
        rm.setText("✕")
        rm.setToolTip("Remove this reference")
        rm.clicked.connect(lambda: on_remove(self))
        lay.addWidget(rm, 0, Qt.AlignTop)
        self.mode = None

    def set_mode(self, mode: str):
        if mode == self.mode:
            return
        self.mode = mode
        precise = mode == "precise"
        self.kind.setVisible(precise)
        self.kind_label.setVisible(precise)
        self.strength_label.setText("Strength" if precise else "Reference strength")
        self.second_label.setText("Fidelity" if precise else "Info extracted")
        self.strength.setToolTip("How strongly the reference's look is copied. High values can also copy "
                                 "its pose and expression." if precise else
                                 "How much this image steers the result.")
        self.second.setToolTip("How strictly it's enforced: high is hard to override with the prompt."
                               if precise else "How much detail is taken from the image. Lower keeps "
                               "mostly composition and colour. Changing it re-encodes the vibe (2 Anlas).")
        self.strength.setValue(1.0 if precise else 0.6)
        self.second.setValue(1.0)
        self._sync()

    def set_v5(self, v5: bool):
        """V5: Strength goes to 5, Fidelity is gone, Outfit and 'Prefer same outfit' appear."""
        if v5 == self.v5 and hasattr(self, "_synced"):
            return
        self.v5 = v5
        self._sync()

    def _sync(self):
        self._synced = True
        precise = self.mode == "precise"
        self.strength.setRange(0.0, 5.0 if (precise and self.v5) else 1.0)
        kind = self.kind.currentData()
        show_prefer = precise and self.v5 and kind in ("character", "character&style")
        self._form.setRowVisible(self.prefer, show_prefer)
        if show_prefer and not self._prefer_touched:
            self.prefer.blockSignals(True)
            self.prefer.setChecked(kind == "character&style")
            self.prefer.blockSignals(False)
        show_second = not (precise and self.v5)
        self._form.setRowVisible(self.second, show_second)

    def payload_item(self, model: str = "") -> dict | None:
        """The reference as NovelAI wants it for this model (None if the model can't use it)."""
        if self.mode == "precise":
            v5 = is_v5(model)
            cap = precise_caption(self.kind.currentData(), self.prefer.isChecked(), v5)
            if cap is None:
                return None
            return {"image": self.prepared["v5" if v5 else "precise"], "caption": cap,
                    "strength": self.strength.value() if v5 else min(1.0, self.strength.value()),
                    "secondary": 0.0 if v5 else 1.0 - self.second.value()}
        return {"image": self.prepared["vibe"], "strength": self.strength.value(), "info": self.second.value()}


class LoraRow(QFrame):
    """One LoRA for the local engine: which file, and how strongly."""

    def __init__(self, names: list[str], on_remove, on_triggers, meta: dict):
        super().__init__()
        self.setObjectName("refRow")
        self.meta = meta
        lay = QHBoxLayout(self)
        lay.setContentsMargins(4, 2, 4, 2)
        self.combo = QComboBox()
        self.combo.setEditable(True)
        self.combo.setInsertPolicy(QComboBox.NoInsert)
        self.combo.setMinimumContentsLength(18)
        self.combo.setSizeAdjustPolicy(QComboBox.AdjustToMinimumContentsLengthWithIcon)
        self.strength = QDoubleSpinBox()
        self.strength.setRange(-2.0, 3.0)
        self.strength.setSingleStep(0.05)
        self.strength.setDecimals(2)
        self.strength.setValue(0.8)
        self.strength.setToolTip("LoRA weight. 0.6–1.0 is typical; negative values push away from it.")
        self.trig = QToolButton()
        self.trig.setText("+tags")
        self.trig.setToolTip("Add this LoRA's trigger words to the prompt")
        self.trig.clicked.connect(lambda: on_triggers(self))
        rm = QToolButton()
        rm.setText("✕")
        rm.clicked.connect(lambda: on_remove(self))
        lay.addWidget(self.combo, 1)
        lay.addWidget(self.strength)
        lay.addWidget(self.trig)
        lay.addWidget(rm)
        self.set_names(names)
        self.combo.currentTextChanged.connect(self._update_tip)

    def set_names(self, names):
        cur = self.name() if self.combo.count() else self.combo.currentText().strip()
        self.combo.blockSignals(True)
        self.combo.clear()
        for n in names:
            self.combo.addItem(local_display_name(n), n)
        i = self.combo.findData(cur)
        if i < 0 and cur:
            i = self.combo.findText(cur)
        if i >= 0:
            self.combo.setCurrentIndex(i)
        elif cur:
            self.combo.setEditText(cur)
        elif names:
            self.combo.setCurrentIndex(0)
        self.combo.blockSignals(False)
        self._update_tip()

    def name(self) -> str:
        i = self.combo.findText(self.combo.currentText())
        if i >= 0 and self.combo.itemData(i):
            return self.combo.itemData(i)
        return self.combo.currentText().strip()

    def set_name(self, name: str):
        i = self.combo.findData(name)
        if i >= 0:
            self.combo.setCurrentIndex(i)
        else:
            self.combo.setEditText(name)
        self._update_tip()

    def _update_tip(self, *_):
        m = self.meta.get(self.name()) or {}
        tip = self.name()
        if m.get("base"):
            tip += f"\nFor: {m['base']}"
        if m.get("triggers"):
            tip += "\nTrigger words: " + ", ".join(m["triggers"])
        self.combo.setToolTip(tip)
        self.trig.setEnabled(bool(m.get("triggers")))


class CivitaiDialog(QDialog):
    """Search Civitai for LoRAs (or paste a link) and download them into ComfyUI's LoRA folder."""

    def __init__(self, win: "MainWindow", base_guess: str = "Any"):
        super().__init__(win)
        self.win, self.cfg = win, win.cfg
        self.setWindowTitle("LoRAs from Civitai")
        self.resize(900, 640)
        self.downloaded: list[dict] = []
        self._workers = []
        self._thumbs: dict[str, QPixmap] = {}
        lay = QVBoxLayout(self)
        top = QHBoxLayout()
        self.query = QLineEdit()
        self.query.setPlaceholderText("Search LoRAs, or paste a civitai.com/models/… link")
        self.query.returnPressed.connect(self.search)
        self.base = QComboBox()
        self.base.addItems(CIVITAI_BASE_MODELS)
        self.base.setCurrentText(base_guess if base_guess in CIVITAI_BASE_MODELS else "Any")
        self.base.setToolTip("Only show LoRAs made for this kind of checkpoint. Pick the one your "
                             "local model is based on (Illustrious, Pony, SDXL…).")
        self.mature = QCheckBox("Mature results")
        self.mature.setChecked(self.cfg.get("civitai_nsfw", False))
        go = QPushButton("Search")
        go.clicked.connect(self.search)
        top.addWidget(self.query, 1)
        top.addWidget(self.base)
        top.addWidget(self.mature)
        top.addWidget(go)
        lay.addLayout(top)
        self.results = QListWidget()
        self.results.setViewMode(QListWidget.IconMode)
        self.results.setIconSize(QSize(150, 150))
        self.results.setGridSize(QSize(190, 230))
        self.results.setResizeMode(QListWidget.Adjust)
        self.results.setMovement(QListWidget.Static)
        self.results.setWordWrap(True)
        self.results.currentItemChanged.connect(self.show_details)
        self.results.itemDoubleClicked.connect(lambda *_: self.download())
        lay.addWidget(self.results, 1)
        self.details = QLabel("Search for a style, character or concept. Downloads go to your LoRA folder.")
        self.details.setWordWrap(True)
        self.details.setTextFormat(Qt.RichText)
        self.details.setOpenExternalLinks(True)
        self.details.setObjectName("dim")
        lay.addWidget(self.details)
        self.bar = QProgressBar()
        self.bar.hide()
        lay.addWidget(self.bar)
        row = QHBoxLayout()
        self.dl_btn = QPushButton("Download && add")
        self.dl_btn.setObjectName("generate")
        self.dl_btn.setEnabled(False)
        self.dl_btn.clicked.connect(self.download)
        close = QPushButton("Close")
        close.clicked.connect(self.accept)
        row.addStretch(1)
        row.addWidget(self.dl_btn)
        row.addWidget(close)
        lay.addLayout(row)
        if not self.cfg.get("comfy_lora_dir"):
            self.details.setText("⚠ Set your LoRA folder first: Settings → Local engine. "
                                 "You can still search.")

    def _run(self, fn, *args, ok=None, err=None):
        w = CallWorker(fn, *args)
        self._workers.append(w)
        w.result.connect(ok or (lambda _r: None))
        w.failed.connect(err or (lambda m: self.details.setText(f"❌ {html.escape(m)}")))
        w.finished.connect(lambda: self._workers.remove(w) if w in self._workers else None)
        w.start()

    def search(self):
        q = self.query.text().strip()
        token = self.cfg.get("civitai_token", "")
        self.cfg.set("civitai_nsfw", self.mature.isChecked())
        self.details.setText("Searching Civitai…")
        self.results.clear()
        if "civitai.com" in q or q.isdigit():
            self._run(civitai_lookup, q, token, ok=lambda it: self.show_results([it]))
        else:
            self._run(civitai_search, q, self.base.currentText(), self.mature.isChecked(), token,
                      ok=self.show_results)

    def show_results(self, items):
        self.results.clear()
        if not items:
            self.details.setText("Nothing found. Try other words or another base model.")
            return
        for it in items:
            li = QListWidgetItem(f"{it['name']}\n{it['base']} · ⬇{fmt_count(it['downloads'])}")
            li.setData(Qt.UserRole, it)
            li.setToolTip(it["name"])
            self.results.addItem(li)
            if it.get("image"):
                self._load_thumb(li, it["image"])
        self.details.setText(f"{len(items)} result(s). Pick one to see details; double-click to download.")
        self.results.setCurrentRow(0)

    def _load_thumb(self, li, url):
        # Civitai image URLs accept a width hint, which keeps thumbnails small.
        small = url.replace("/original=true/", "/width=300/") if "/original=true/" in url else url

        def done(data, li=li):
            pix = QPixmap()
            if pix.loadFromData(data):
                try:
                    li.setIcon(QIcon(pix.scaled(150, 150, Qt.KeepAspectRatio, Qt.SmoothTransformation)))
                except RuntimeError:
                    pass
        self._run(fetch_bytes, small, ok=done, err=lambda _m: None)

    def show_details(self, cur, _prev=None):
        it = cur.data(Qt.UserRole) if cur else None
        self.dl_btn.setEnabled(bool(it))
        if not it:
            return
        size = (f"{it['size_kb'] / 1024:.0f} MB" if it.get("size_kb", 0) >= 1024 else "under 1 MB") if it.get("size_kb") else "size unknown"
        trig = ", ".join(html.escape(t) for t in it["triggers"]) or "none listed"
        self.details.setText(
            f"<b>{html.escape(it['name'])}</b> — {html.escape(it['version'])} · for <b>{html.escape(it['base'])}</b>"
            f" · {size} · <a href='{html.escape(it['page'])}'>open on Civitai</a><br>"
            f"Trigger words: {trig}<br>File: {html.escape(it['file'])}")

    def download(self):
        cur = self.results.currentItem()
        it = cur.data(Qt.UserRole) if cur else None
        folder = self.cfg.get("comfy_lora_dir", "")
        if not it:
            return
        if not folder:
            self.details.setText("⚠ Set your LoRA folder first: Settings → Local engine.")
            return
        self.dl_btn.setEnabled(False)
        self.bar.setRange(0, 0)
        self.bar.show()
        self._sig = _ProgressRelay()
        self._sig.progress.connect(lambda d, t: (self.bar.setRange(0, max(1, t // 1024)),
                                                 self.bar.setValue(d // 1024)) if t else None)

        def ok(path, it=it):
            self.bar.hide()
            self.dl_btn.setEnabled(True)
            meta = dict(self.cfg.get("lora_meta", {}))
            info = {"name": it["name"], "base": it["base"], "triggers": it["triggers"], "page": it["page"]}
            meta[path.name] = info
            self.cfg.set("lora_meta", meta)
            self.cfg.save()
            self.downloaded.append({"file": path.name, **info})
            self.details.setText(f"✅ Saved <b>{html.escape(path.name)}</b>. It's added to your LoRA list.")

        def err(m):
            self.bar.hide()
            self.dl_btn.setEnabled(True)
            self.details.setText(f"❌ {html.escape(m)}")
        self._run(civitai_download, it, folder, self.cfg.get("civitai_token", ""), self._sig.progress.emit,
                  ok=ok, err=err)


class _ProgressRelay(QObject):
    progress = Signal(object, object)


HEADINGS: list = []      # (label, base text) — reworded when the theme changes


def fullwidth(text: str) -> str:
    return "".join(chr(ord(ch) + 0xFEE0) if "!" <= ch <= "~" else ("\u3000" if ch == " " else ch) for ch in text)


def heading_text(base: str) -> str:
    st = T.get("style")
    if T["retro"]:
        return f"> {base.upper()}"
    if st == "soviet":
        return f"★ {base.upper()}"
    if st == "vapor":
        return fullwidth(base.upper())
    if st == "metro":
        return base.lower()
    return base


def group_title(base: str) -> str:
    st = T.get("style")
    if T["retro"]:
        return f"[ {base.upper()} ]"
    if st == "soviet":
        return f"★ {base.upper()}"
    if st == "vapor":
        return f"✧ {base.lower()} ✧"
    if st == "metro":
        return base.lower()
    return base


def labelled(text):
    lab = QLabel(heading_text(text))
    lab.setObjectName("heading")
    lab.setProperty("baseText", text)
    return lab


# ----------------------------------------------------------------------------
# Brand: the Gerät unit (logo) and the goose (mascot). Same shapes as the logo sheet.
# ----------------------------------------------------------------------------

BRAND = {"phosphor": "#5dff8f", "amber": "#ffb33d", "body": "#ebe7df", "screen": "#06120a", "grille": "#2a2926"}


def unit_svg(small: bool = False, phosphor=None, body=None, screen=None, grille=None, amber=None) -> str:
    """The logo: a radio-style unit with a phosphor screen, speaker grille and two status
    lamps on top (they double as the umlaut). Small sizes drop the grille and enlarge the prompt."""
    c = phosphor or BRAND["phosphor"]
    am = amber or BRAND["amber"]
    body, screen, grille = body or BRAND["body"], screen or BRAND["screen"], grille or BRAND["grille"]
    o = f'<rect x="0" y="0" width="100" height="100" rx="20" fill="{body}"/>'
    o += f'<circle cx="30" cy="16" r="5.5" fill="{c}"/><circle cx="44" cy="16" r="5.5" fill="{am}"/>'
    if small:
        o += f'<rect x="14" y="28" width="72" height="56" rx="7" fill="{screen}"/>'
        x, y, k = 26, 46, 1.4
    else:
        o += f'<rect x="14" y="28" width="46" height="56" rx="7" fill="{screen}"/>'
        x, y, k = 22, 48, 1.0
    o += (f'<path d="M{x} {y} L{x+8*k} {y+7*k} L{x} {y+14*k}" fill="none" stroke="{c}" '
          f'stroke-width="{4*k}" stroke-linecap="square"/>'
          f'<rect x="{x+12*k}" y="{y+10*k}" width="{12*k}" height="{5*k}" fill="{c}"/>')
    if not small:
        o += "".join(f'<circle cx="{gx}" cy="{gy}" r="2.9" fill="{grille}"/>'
                     for gy in (34, 45.5, 57, 68.5, 80) for gx in (70, 79, 88))
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">{o}</svg>'


def _star(cx, cy, r, fill):
    pts = []
    for i in range(10):
        a = math.pi / 2 + i * math.pi / 5
        rr = r if i % 2 == 0 else r * 0.42
        pts.append(f"{cx + rr * math.cos(a):.2f},{cy - rr * math.sin(a):.2f}")
    return f'<polygon points="{" ".join(pts)}" fill="{fill}"/>'


# Where the head is in each pose: (centre x, centre y, rx, ry), plus neck and beak.
GOOSE_POSES = {
    "up": ((86, 28, 10, 8.5), "M80 74 C86 58 82 46 84 36", "M94 24 L110 28 L94 32 Z"),
    "work": ((99, 72, 9, 7.5), "M80 74 C90 64 94 60 96 66", "M104 76 L110 88 L100 80 Z"),
    "peck0": ((99, 96, 9, 7.5), "M80 74 C92 76 96 86 97 92", "M104 99 L107 110 L100 103 Z"),
    "peck1": ((97, 82, 9, 7.5), "M80 74 C90 68 94 72 95 80", "M103 83 L113 89 L102 88 Z"),
}


def goose_outfit(outfit: str, head, c) -> str:
    """Little hats and accessories for the themed looks."""
    cx, cy, rx, ry = head
    if outfit == "ushanka":          # Soviet: fur hat with a red star
        return (f'<rect x="{cx - 12}" y="{cy - 17}" width="22" height="11" rx="4" fill="#6b4a2b"/>'
                f'<rect x="{cx - 13}" y="{cy - 8}" width="6" height="12" rx="2" fill="#6b4a2b"/>'
                f'<rect x="{cx - 13}" y="{cy - 9}" width="24" height="4.5" rx="2" fill="#8d6a45"/>'
                + _star(cx - 1, cy - 12, 4.2, "#d8261d"))
    if outfit == "shades":           # Vaporwave: pixel sunglasses
        return (f'<path d="M{cx - 9} {cy - 5} L{cx - 2} {cy - 5}" stroke="#14072a" stroke-width="2"/>'
                f'<rect x="{cx - 3}" y="{cy - 7}" width="13" height="5" fill="#14072a"/>'
                f'<rect x="{cx - 1}" y="{cy - 6}" width="3" height="2" fill="#01cdfe"/>'
                f'<rect x="{cx + 5}" y="{cy - 6}" width="3" height="2" fill="#01cdfe"/>')
    if outfit == "headphones":       # Metro: flat headphones
        return (f'<path d="M{cx - 8} {cy - 1} A9 9.5 0 0 1 {cx + 7} {cy - 6}" fill="none" '
                f'stroke="#1d1d1d" stroke-width="3"/>'
                f'<rect x="{cx - 11}" y="{cy - 4}" width="7" height="9" fill="#e3008c"/>')
    if outfit == "leaf":             # Frutiger Aero: a fresh leaf and some bubbles
        return (f'<path d="M{cx - 1} {cy - ry + 1} Q{cx + 1} {cy - ry - 13} {cx + 11} {cy - ry - 12} '
                f'Q{cx + 8} {cy - ry - 3} {cx - 1} {cy - ry + 1} Z" fill="#53c43f"/>'
                f'<path d="M{cx - 1} {cy - ry + 1} Q{cx + 4} {cy - ry - 6} {cx + 9} {cy - ry - 10}" '
                f'fill="none" stroke="#2f8a24" stroke-width="1"/>'
                '<circle cx="22" cy="50" r="6" fill="#bfe9ff" fill-opacity="0.55" stroke="#ffffff" stroke-width="1.2"/>'
                '<circle cx="20" cy="48" r="1.6" fill="#ffffff"/>'
                '<circle cx="35" cy="38" r="3.5" fill="#bfe9ff" fill-opacity="0.55" stroke="#ffffff" stroke-width="1"/>')
    return ""


def goose_svg(state: str = "idle", color=None, bg="#020904", beak=None, outfit: str = "",
              frame: int = 0, bread=("#c98a3d", "#f3d79e")) -> str:
    """The mascot, GOOSE.SYS. States: idle, work, error, done, peck (frame 0/1: pecking at bread)."""
    c = color or BRAND["phosphor"]
    bk = beak or BRAND["amber"]
    o = f'<path d="M30 80 L14 70 L26 92 Z" fill="{c}"/><ellipse cx="58" cy="84" rx="34" ry="19" fill="{c}"/>'
    if state == "done":
        o += f'<path d="M48 72 L38 44 L62 66 Z" fill="{c}"/>'
    else:
        o += f'<path d="M40 82 Q58 70 78 82" fill="none" stroke="{bg}" stroke-width="3" stroke-linecap="round"/>'
    o += (f'<path d="M50 102 L50 113 M66 102 L66 113" stroke="{bk}" stroke-width="3.5"/>'
          f'<path d="M50 113 L57 113 M66 113 L73 113" stroke="{bk}" stroke-width="3.5" stroke-linecap="round"/>')
    pose = {"work": "work", "peck": f"peck{frame % 2}"}.get(state, "up")
    head, neck, beak_path = GOOSE_POSES[pose]
    cx, cy, rx, ry = head
    if state == "peck":
        crust, crumb = bread
        o += (f'<path d="M92 117 L92 108 Q90 102 96 101 Q102 99 108 101 Q114 102 112 108 L112 117 Z" fill="{crust}"/>'
              f'<path d="M95 115 L95 108 Q94 104 98 104 Q102 103 106 104 Q110 105 109 108 L109 115 Z" fill="{crumb}"/>')
        if frame % 2:
            o += (f'<rect x="113" y="98" width="2.5" height="2.5" fill="{crust}"/>'
                  f'<rect x="104" y="95" width="2" height="2" fill="{crumb}"/>')
    o += (f'<path d="{neck}" fill="none" stroke="{c}" stroke-width="{10 if pose == "up" else 9.5}" '
          f'stroke-linecap="round"/><ellipse cx="{cx}" cy="{cy}" rx="{rx}" ry="{ry}" fill="{c}"/>'
          f'<path d="{beak_path}" fill="{bk}"/>')
    if state == "work":
        o += (f'<rect x="99" y="68" width="3" height="3" fill="{bg}"/>'
              f'<rect x="88" y="94" width="26" height="18" rx="3" fill="none" stroke="{c}" stroke-width="2.5"/>'
              + (f'<rect x="93" y="104" width="8" height="3" fill="{c}"/>' if frame % 2 == 0 else
                 f'<rect x="93" y="99" width="14" height="2.5" fill="{c}"/>'
                 f'<rect x="93" y="104" width="5" height="3" fill="{c}"/>'))
    elif state == "error":
        o += (f'<path d="M85 23 L90 28 M90 23 L85 28" stroke="{bg}" stroke-width="2"/>'
              f'<path d="M66 10 L70 22 M74 8 L74 20 M82 8 L78 20" stroke="{c}" stroke-width="2.5" stroke-linecap="round"/>')
    elif state == "peck":
        o += f'<rect x="{cx}" y="{cy - 4}" width="3" height="3" fill="{bg}"/>'
    else:
        o += f'<rect x="86" y="24" width="3.5" height="3.5" fill="{bg}"/>'
    o += goose_outfit(outfit, head, c)
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120">{o}</svg>'


def svg_pixmap(svg_text: str, size: int, dpr: float = 1.0) -> QPixmap:
    from PySide6.QtSvg import QSvgRenderer
    from PySide6.QtCore import QByteArray
    px = max(1, round(size * dpr))
    img = QImage(px, px, QImage.Format_ARGB32_Premultiplied)
    img.fill(Qt.transparent)
    p = QPainter(img)
    p.setRenderHint(QPainter.Antialiasing)
    QSvgRenderer(QByteArray(svg_text.encode("utf-8"))).render(p)
    p.end()
    pix = QPixmap.fromImage(img)
    pix.setDevicePixelRatio(dpr)
    return pix


def make_icon_pixmap(size=256) -> QPixmap:
    return svg_pixmap(unit_svg(small=size <= 32), size)


def app_icon() -> QIcon:
    icon = QIcon()
    for sz in (16, 24, 32, 48, 64, 128, 256):
        icon.addPixmap(make_icon_pixmap(sz))
    return icon


def goose_pixmap(state="idle", size=96, bg=None, dpr=1.0, frame=0) -> QPixmap:
    """The goose in the current theme's colours, wearing the theme's outfit."""
    color = T.get("goose") or (T["text"] if T["key"] != "light" else "#2a2926")
    beak = T.get("beak") or BRAND["amber"]
    bread = (beak, T["dim"]) if T["retro"] else ("#c98a3d", "#f3d79e")
    return svg_pixmap(goose_svg(state, color, bg or T["field"], beak, T.get("outfit", ""), frame, bread), size, dpr)


class GooseLabel(QLabel):
    """The little status-bar goose: idle, working, error or done."""

    def __init__(self, size=22):
        super().__init__()
        self._size = size
        self.state = "idle"
        self.setFixedSize(size + 6, size)
        self.setAlignment(Qt.AlignCenter)
        self.render_state()

    def set_state(self, state):
        if state != self.state:
            self.state = state
            if not hasattr(self, "_anim"):
                self._frame = 0
                self._anim = QTimer(self, interval=380, timeout=self._tick)
            self._anim.start() if state in ("work", "peck") else self._anim.stop()
            self.render_state()

    def _tick(self):
        self._frame += 1
        self.render_state()

    def render_state(self):
        self.setPixmap(goose_pixmap(self.state, self._size, bg=T["panel"], dpr=self.devicePixelRatioF(),
                                    frame=getattr(self, "_frame", 0)))
        tips = {"idle": "GOOSE.SYS: idle", "work": "GOOSE.SYS: working…", "peck": "GOOSE.SYS: waiting (snack break)",
                "error": "GOOSE.SYS: something went wrong", "done": "GOOSE.SYS: done"}
        self.setToolTip(tips.get(self.state, ""))



# ----------------------------------------------------------------------------
# Image tab
# ----------------------------------------------------------------------------

class ImageTab(QWidget):
    def __init__(self, win: "MainWindow"):
        super().__init__()
        self.win = win
        self.cfg = win.cfg
        self.worker: ImageWorker | None = None
        self.current_bytes: bytes | None = None
        self.current_seed: int | None = None
        self.characters: list[CharacterRow] = []
        self._last_family = None

        split = QSplitter(Qt.Horizontal, self)
        outer = QHBoxLayout(self)
        outer.addWidget(split)

        # ---- left: controls in a scroll area
        controls = QWidget()
        form = QVBoxLayout(controls)

        self.model = QComboBox()
        for name, mid in IMAGE_MODELS:
            self.model.addItem(name, mid)
        form.addWidget(labelled("Model"))
        form.addWidget(self.model)

        prow = QHBoxLayout()
        prow.addWidget(labelled("Prompt"))
        prow.addStretch(1)
        tb = QToolButton()
        tb.setText("Tags…")
        tb.setToolTip("Browse art styles, mediums and artists, and add them to the prompt")
        tb.clicked.connect(self.open_tag_browser)
        prow.addWidget(tb)
        form.addLayout(prow)
        self.prompt = QPlainTextEdit()
        self.prompt.setPlaceholderText("1girl, silver hair, starry night, city lights, looking at viewer")
        self.prompt.setMinimumHeight(110)
        form.addWidget(self.prompt)

        qrow = QHBoxLayout()
        self.quality = QCheckBox("Add quality tags")
        self.quality.setChecked(True)
        self.quality_tags = QLineEdit()
        self.quality_tags.setToolTip("Appended to the end of your prompt when the box is ticked.")
        qrow.addWidget(self.quality)
        qrow.addWidget(self.quality_tags, 1)
        form.addLayout(qrow)

        form.addWidget(labelled("Undesired content"))
        self.negative = QPlainTextEdit()
        self.negative.setMinimumHeight(70)
        form.addWidget(self.negative)
        model_fn = self.tag_model
        self.completers = [TagCompleter(win, self.prompt, model_fn),
                           TagCompleter(win, self.negative, model_fn)]

        # base image (img2img)
        self.base: dict | None = None
        self.base_box = QGroupBox("Base image (img2img)")
        bb = QVBoxLayout(self.base_box)
        top = QHBoxLayout()
        self.base_thumb = QLabel()
        self.base_thumb.setFixedSize(76, 76)
        self.base_thumb.setAlignment(Qt.AlignCenter)
        self.base_thumb.setObjectName("baseThumb")
        top.addWidget(self.base_thumb)
        col = QVBoxLayout()
        self.base_info = QLabel()
        self.base_info.setWordWrap(True)
        self.base_info.setObjectName("dim")
        col.addWidget(self.base_info)
        brow = QHBoxLayout()
        self.base_load = QPushButton("Load file…")
        self.base_load.setToolTip("Use an image from your computer as the base")
        self.base_load.clicked.connect(self.load_base_file)
        self.base_clear = QPushButton("Remove")
        self.base_clear.clicked.connect(self.clear_base)
        brow.addWidget(self.base_load)
        brow.addWidget(self.base_clear)
        brow.addStretch(1)
        col.addLayout(brow)
        top.addLayout(col, 1)
        bb.addLayout(top)
        sf = QFormLayout()
        self.strength, s_row = self._slider_pair(0.01, 0.99, 0.7,
            "Strength: how much the image may change. Low keeps it close to the base; "
            "high treats the base as a loose guide.")
        self.noise, n_row = self._slider_pair(0.0, 0.99, 0.0,
            "Noise: adds fresh noise to the base before generating — brings in new detail "
            "and texture. Usually keep it below Strength.")
        sf.addRow("Strength", s_row)
        sf.addRow("Noise", n_row)
        bb.addLayout(sf)
        self.strength.valueChanged.connect(self.update_cost)
        form.addWidget(self.base_box)

        # references (NovelAI): Precise Reference or Vibe Transfer
        self.refs: list[RefRow] = []
        self.refs_box = QGroupBox("References (V4.5 / V5)")
        rb = QVBoxLayout(self.refs_box)
        self.ref_mode = QComboBox()
        self.ref_mode.addItem("Precise Reference — keep a character or style", "precise")
        self.ref_mode.addItem("Vibe Transfer — borrow the overall feel", "vibe")
        self.ref_mode.setToolTip("NovelAI's stand-ins for LoRAs. They can't be combined: pick one.")
        rb.addWidget(self.ref_mode)
        self.ref_list = QVBoxLayout()
        rb.addLayout(self.ref_list)
        rrow = QHBoxLayout()
        self.ref_add = QPushButton("+ Add image…")
        self.ref_add.clicked.connect(self.add_reference_file)
        rrow.addWidget(self.ref_add)
        rrow.addStretch(1)
        rb.addLayout(rrow)
        self.ref_note = QLabel()
        self.ref_note.setWordWrap(True)
        self.ref_note.setObjectName("dim")
        rb.addWidget(self.ref_note)
        self.ref_mode.currentIndexChanged.connect(self.refresh_refs)
        form.addWidget(self.refs_box)

        # LoRAs (local engine)
        self.loras: list[LoraRow] = []
        self.local_models: dict = {"checkpoints": [], "loras": []}
        self.lora_box = QGroupBox("LoRAs (local engine)")
        lb = QVBoxLayout(self.lora_box)
        self.lora_list = QVBoxLayout()
        lb.addLayout(self.lora_list)
        lrow = QHBoxLayout()
        add_lora = QPushButton("+ Add LoRA")
        add_lora.clicked.connect(lambda: self.add_lora())
        civ = QPushButton("Browse Civitai…")
        civ.setToolTip("Find LoRAs on Civitai and download them straight into ComfyUI")
        civ.clicked.connect(self.browse_civitai)
        ref = QToolButton()
        ref.setText("⟳")
        ref.setToolTip("Reload checkpoints and LoRAs from ComfyUI")
        ref.clicked.connect(lambda: self.refresh_local(quiet=False))
        lrow.addWidget(add_lora)
        lrow.addWidget(civ)
        lrow.addStretch(1)
        lrow.addWidget(ref)
        lb.addLayout(lrow)
        self.lora_note = QLabel("Stack as many as you like. Weights around 0.6–1.0 are typical.")
        self.lora_note.setWordWrap(True)
        self.lora_note.setObjectName("dim")
        lb.addWidget(self.lora_note)
        form.addWidget(self.lora_box)

        # characters
        self.char_box = QGroupBox("Characters (V4 and newer)")
        cb = QVBoxLayout(self.char_box)
        self.char_list = QVBoxLayout()
        cb.addLayout(self.char_list)
        add_char = QPushButton("+ Add character")
        add_char.clicked.connect(lambda: self.add_character())
        cb.addWidget(add_char)
        hint = QLabel("Describe each person separately; the base prompt sets the scene.")
        hint.setWordWrap(True)
        hint.setObjectName("dim")
        cb.addWidget(hint)
        form.addWidget(self.char_box)

        # size
        sz = QGroupBox("Size")
        szl = QFormLayout(sz)
        self.size_preset = QComboBox()
        for name, w, h in SIZE_PRESETS:
            self.size_preset.addItem(name, (w, h))
        self.width_ = QSpinBox()
        self.height_ = QSpinBox()
        for sb in (self.width_, self.height_):
            sb.setRange(64, 2048)
            sb.setSingleStep(64)
        szl.addRow("Preset", self.size_preset)
        wh = QHBoxLayout()
        wh.addWidget(self.width_)
        wh.addWidget(QLabel("×"))
        wh.addWidget(self.height_)
        szl.addRow("Width × height", wh)
        form.addWidget(sz)

        # sampling
        smp = QGroupBox("Sampling")
        sl = QFormLayout(smp)
        self.steps = QSpinBox()
        self.steps.setRange(1, 50)
        self.scale = QDoubleSpinBox()
        self.scale.setRange(0, 10)
        self.scale.setSingleStep(0.1)
        self.scale.setDecimals(1)
        self.rescale = QDoubleSpinBox()
        self.rescale.setRange(0, 1)
        self.rescale.setSingleStep(0.02)
        self.rescale.setDecimals(2)
        self.sampler = QComboBox()
        for name, sid in SAMPLERS:
            self.sampler.addItem(name, sid)
        self.schedule = QComboBox()
        self.schedule.addItems(SCHEDULES)
        self.variety = QCheckBox("Variety boost")
        self.variety.setToolTip("Skips guidance at high noise levels for more varied compositions (V4/V4.5).")
        seedrow = QHBoxLayout()
        self.seed = QLineEdit()
        self.seed.setPlaceholderText("random")
        self.seed.setValidator(QRegularExpressionValidator(QRegularExpression(r"\d{0,10}")))
        reuse = QToolButton()
        reuse.setText("↺")
        reuse.setToolTip("Reuse the seed of the image being shown")
        reuse.clicked.connect(self.reuse_seed)
        clear = QToolButton()
        clear.setText("🎲")
        clear.setToolTip("Random seed")
        clear.clicked.connect(lambda: self.seed.clear())
        seedrow.addWidget(self.seed, 1)
        seedrow.addWidget(reuse)
        seedrow.addWidget(clear)
        self.count = QSpinBox()
        self.count.setRange(1, 8)
        self.count.setToolTip("Images are requested one after another (each costs Anlas unless free).")
        sl.addRow("Steps", self.steps)
        sl.addRow("Prompt guidance", self.scale)
        sl.addRow("Guidance rescale", self.rescale)
        sl.addRow("Sampler", self.sampler)
        sl.addRow("Noise schedule", self.schedule)
        sl.addRow("Seed", seedrow)
        sl.addRow("Images", self.count)
        sl.addRow("", self.variety)
        self.clip_skip = QSpinBox()
        self.clip_skip.setRange(1, 4)
        self.clip_skip.setToolTip("CLIP skip for the local engine. Pony models usually want 2; "
                                  "most Illustrious/NoobAI models 1 or 2.")
        sl.addRow("CLIP skip", self.clip_skip)
        self._sampling_form = sl
        form.addWidget(smp)

        self.opus_free = QCheckBox("Keep within Opus free-generation limits")
        self.opus_free.setToolTip("Caps size to 1024×1024 pixels' worth and steps to 28 so Opus "
                                  "members don't spend Anlas (V5 has its own weekly allowance).")
        form.addWidget(self.opus_free)
        self.live = QCheckBox("Live preview (watch each step as it's made)")
        self.live.setToolTip("Streams the in-progress image from NovelAI, like the website does.")
        form.addWidget(self.live)
        form.addStretch(1)

        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setWidget(controls)
        scroll.setMinimumWidth(380)
        scroll.setFrameShape(QFrame.NoFrame)

        left = QWidget()
        ll = QVBoxLayout(left)
        ll.setContentsMargins(0, 0, 0, 0)
        ll.addWidget(scroll, 1)
        btns = QHBoxLayout()
        self.gen_btn = QPushButton("Generate")
        self.gen_btn.setDefault(True)
        self.gen_btn.setMinimumHeight(36)
        self.gen_btn.setObjectName("generate")
        self.gen_btn.clicked.connect(self.generate)
        self.stop_btn = QPushButton("Stop")
        self.stop_btn.setEnabled(False)
        self.stop_btn.clicked.connect(self.stop)
        btns.addWidget(self.gen_btn, 3)
        btns.addWidget(self.stop_btn, 1)
        ll.addLayout(btns)
        split.addWidget(left)

        # ---- right: preview + batch strip + history
        right = QWidget()
        rl = QVBoxLayout(right)
        self.view = ZoomView()
        rl.addWidget(self.view, 1)
        self.step_bar = QProgressBar()
        self.step_bar.setTextVisible(True)
        self.step_bar.setFixedHeight(18)
        self.step_bar.hide()
        rl.addWidget(self.step_bar)
        self.info = QLabel("")
        self.info.setObjectName("dim")
        self.info.setWordWrap(True)
        self.info.setMinimumHeight(42)
        self.info.setAlignment(Qt.AlignLeft | Qt.AlignTop)
        rl.addWidget(self.info)
        act = QHBoxLayout()
        self.fit_btn = QPushButton("Fit")
        self.fit_btn.setToolTip("Fit the image to the window (Ctrl+0)")
        self.one_btn = QPushButton("100%")
        self.one_btn.setToolTip("Actual pixels (Ctrl+1). Double-clicking the image also toggles this.")
        self.zoom_out_btn = QToolButton()
        self.zoom_out_btn.setText("−")
        self.zoom_out_btn.setToolTip("Zoom out (Ctrl+−)")
        self.zoom_in_btn = QToolButton()
        self.zoom_in_btn.setText("+")
        self.zoom_in_btn.setToolTip("Zoom in (Ctrl++) — or scroll over the image")
        self.zoom_label = QLabel("")
        self.zoom_label.setMinimumWidth(48)
        self.zoom_label.setObjectName("dim")
        self.fit_btn.clicked.connect(self.view.fit)
        self.one_btn.clicked.connect(self.view.actual_size)
        self.zoom_in_btn.clicked.connect(lambda: self.view.zoom_by(1.25))
        self.zoom_out_btn.clicked.connect(lambda: self.view.zoom_by(0.8))
        self.view.zoomChanged.connect(self.on_zoom_changed)
        self.base_btn = QPushButton("Use as base")
        self.base_btn.setToolTip("Generate from this image (img2img) with Strength and Noise")
        self.base_btn.clicked.connect(self.use_current_as_base)
        self.save_btn = QPushButton("Save as…")
        self.copy_btn = QPushButton("Copy")
        self.folder_btn = QPushButton("Open output folder")
        self.save_btn.clicked.connect(self.save_as)
        self.copy_btn.clicked.connect(self.copy_image)
        self.folder_btn.clicked.connect(self.open_folder)
        for b in (self.save_btn, self.copy_btn, self.fit_btn, self.one_btn,
                  self.zoom_in_btn, self.zoom_out_btn, self.base_btn):
            b.setEnabled(False)
        for w in (self.fit_btn, self.one_btn, self.zoom_out_btn, self.zoom_in_btn, self.zoom_label):
            act.addWidget(w)
        act.addSpacing(12)
        act.addWidget(self.base_btn)
        self.more_btn = QToolButton()
        self.more_btn.setText("More ▾")
        self.more_btn.setPopupMode(QToolButton.InstantPopup)
        self.more_menu = QMenu(self.more_btn)
        self.more_menu.aboutToShow.connect(lambda: self.fill_image_menu(self.more_menu))
        self.more_btn.setMenu(self.more_menu)
        self.more_btn.setEnabled(False)
        act.addWidget(self.more_btn)
        act.addWidget(self.save_btn)
        act.addWidget(self.copy_btn)
        act.addStretch(1)
        act.addWidget(self.folder_btn)
        rl.addLayout(act)

        # images in the selected batch (only shown for batches of 2+)
        self.batch_label = QLabel("")
        self.batch_label.setObjectName("heading")
        self.batch_strip = QListWidget()
        self.batch_strip.setViewMode(QListWidget.IconMode)
        self.batch_strip.setFlow(QListWidget.LeftToRight)
        self.batch_strip.setWrapping(False)
        self.batch_strip.setIconSize(QSize(60, 60))
        self.batch_strip.setFixedHeight(92)
        self.batch_strip.setVerticalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        self.batch_strip.setStyleSheet(strip_style())
        self.batch_strip.setMovement(QListWidget.Static)
        self.batch_strip.currentItemChanged.connect(self.show_batch_image)
        self.batch_box = QWidget()
        bl = QVBoxLayout(self.batch_box)
        bl.setContentsMargins(0, 4, 0, 0)
        bl.addWidget(self.batch_label)
        bl.addWidget(self.batch_strip)
        self.batch_box.hide()
        rl.addWidget(self.batch_box)

        hist_label = labelled("History")
        hist_label.setToolTip("One tile per generation; batches show a ×N badge.")
        rl.addWidget(hist_label)
        self.history = QListWidget()
        self.history.setViewMode(QListWidget.IconMode)
        self.history.setFlow(QListWidget.LeftToRight)
        self.history.setWrapping(False)
        self.history.setIconSize(QSize(84, 84))
        self.history.setFixedHeight(122)
        self.history.setVerticalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        self.history.setMovement(QListWidget.Static)
        self.history.setStyleSheet(strip_style())
        self.history.currentItemChanged.connect(self.show_batch)
        rl.addWidget(self.history)
        for w in (self.view, self.batch_strip, self.history):
            w.setContextMenuPolicy(Qt.CustomContextMenu)
            w.customContextMenuRequested.connect(lambda pos, w=w: self.image_menu(w, pos))
        for keys, slot in (("Ctrl+0", self.view.fit), ("Ctrl+1", self.view.actual_size),
                           ("Ctrl++", lambda: self.view.zoom_by(1.25)),
                           ("Ctrl+=", lambda: self.view.zoom_by(1.25)),
                           ("Ctrl+-", lambda: self.view.zoom_by(0.8))):
            QShortcut(QKeySequence(keys), self, activated=slot, context=Qt.WidgetWithChildrenShortcut)
        split.addWidget(right)
        split.setStretchFactor(0, 0)
        split.setStretchFactor(1, 1)
        split.setSizes([420, 800])

        QShortcut(QKeySequence("Ctrl+Return"), self, activated=self.generate,
                  context=Qt.WidgetWithChildrenShortcut)

        self.model.currentIndexChanged.connect(self.on_model_changed)
        self.size_preset.currentIndexChanged.connect(self.on_preset_changed)
        self.width_.valueChanged.connect(self.on_dims_edited)
        self.height_.valueChanged.connect(self.on_dims_edited)
        self.load_settings()
        self._estimate = {"label": "", "total": 0}
        self._batch = None
        self._dims = None
        self.batches: dict[int, dict] = {}   # id -> batch; Qt items only hold the id
        for sig in (self.model.currentIndexChanged, self.width_.valueChanged, self.height_.valueChanged,
                    self.steps.valueChanged, self.count.valueChanged, self.opus_free.toggled):
            sig.connect(self.update_cost)
        self.refresh_base_ui()

    # ---- settings
    def load_settings(self):
        s = self.cfg.get("image", {})
        if is_local(s.get("model")):
            self.add_local_placeholder(s["model"])
        idx = self.model.findData(s.get("model", "nai-diffusion-4-5-full"))
        self.model.setCurrentIndex(max(idx, 0))
        self.on_model_changed(force=True)
        self.prompt.setPlainText(s.get("prompt", ""))
        if "negative" in s:
            self.negative.setPlainText(s["negative"])
        if "quality_tags" in s:
            self.quality_tags.setText(s["quality_tags"])
        self.quality.setChecked(s.get("quality", True))
        w, h = s.get("width", 832), s.get("height", 1216)
        self.width_.blockSignals(True)
        self.height_.blockSignals(True)
        self.width_.setValue(w)
        self.height_.setValue(h)
        self.width_.blockSignals(False)
        self.height_.blockSignals(False)
        self.on_dims_edited()
        self.steps.setValue(s.get("steps", 28))
        self.scale.setValue(s.get("scale", 5.0))
        self.rescale.setValue(s.get("cfg_rescale", 0.0))
        self.sampler.setCurrentIndex(max(self.sampler.findData(s.get("sampler", "k_euler_ancestral")), 0))
        self.schedule.setCurrentText(s.get("schedule", "karras"))
        self.variety.setChecked(s.get("variety", False))
        self.count.setValue(s.get("count", 1))
        self.opus_free.setChecked(s.get("opus_free", True))
        self.live.setChecked(s.get("live", True))
        self.strength.setValue(s.get("strength", 0.7))
        self.noise.setValue(s.get("noise", 0.0))
        for c in s.get("characters", []):
            row = self.add_character()
            row.prompt.setText(c.get("prompt", ""))
            row.uc.setText(c.get("uc", ""))
        self.clip_skip.setValue(s.get("clip_skip", 2))
        self.ref_mode.setCurrentIndex(max(0, self.ref_mode.findData(s.get("ref_mode", "precise"))))
        for lo in s.get("loras", []):
            row = self.add_lora()
            row.set_name(lo.get("name", ""))
            row.strength.setValue(lo.get("strength", 0.8))

    def store_settings(self):
        self.cfg.set("image", {
            "model": self.model.currentData(),
            "prompt": self.prompt.toPlainText(),
            "negative": self.negative.toPlainText(),
            "quality": self.quality.isChecked(),
            "quality_tags": self.quality_tags.text(),
            "width": self.width_.value(), "height": self.height_.value(),
            "steps": self.steps.value(), "scale": self.scale.value(),
            "cfg_rescale": self.rescale.value(),
            "sampler": self.sampler.currentData(), "schedule": self.schedule.currentText(),
            "variety": self.variety.isChecked(), "count": self.count.value(),
            "opus_free": self.opus_free.isChecked(),
            "live": self.live.isChecked(),
            "strength": self.strength.value(), "noise": self.noise.value(),
            "characters": [{"prompt": r.prompt.text(), "uc": r.uc.text()} for r in self.characters],
            "clip_skip": self.clip_skip.value(),
            "ref_mode": self.ref_mode.currentData(),
            "loras": [{"name": r.name(), "strength": r.strength.value()} for r in self.loras if r.name()],
        })

    # ---- UI reactions
    def on_model_changed(self, *_args, force=False):
        model = self.model.currentData() or ""
        local = is_local(model)
        family = "local" if local else "v4" if is_v4_plus(model) else "v3"
        defaults = {"v4": (QUALITY_V4, UC_V4), "v3": (QUALITY_V3, UC_V3), "local": (QUALITY_LOCAL, UC_LOCAL)}
        self.char_box.setVisible(not local)
        self.char_box.setEnabled(family == "v4")
        self.refs_box.setVisible(not local)
        self.lora_box.setVisible(local)
        self.opus_free.setVisible(not local)
        self._sampling_form.setRowVisible(self.variety, not local)
        self._sampling_form.setRowVisible(self.clip_skip, local)
        self._sampling_form.setRowVisible(self.rescale, not local)
        if family != self._last_family or force:
            old_q, old_uc = defaults.get(self._last_family or "v4")
            q, uc = defaults[family]
            if force or self.quality_tags.text().strip() in ("", old_q):
                self.quality_tags.setText(q)
            if force or self.negative.toPlainText().strip() in ("", old_uc):
                self.negative.setPlainText(uc)
            self._last_family = family
        if local:
            self.cfg.set("last_local_model", model)
        self.refresh_refs()

    def tag_model(self) -> str:
        """Model to ask NovelAI for tag suggestions (local checkpoints use Danbooru tags too)."""
        m = self.model.currentData() or ""
        return "nai-diffusion-4-5-full" if is_local(m) or m.startswith("nai-diffusion-5") else m

    # ---- local engine (ComfyUI)
    def add_local_placeholder(self, model_id: str):
        if self.model.findData(model_id) >= 0:
            return
        if not any(is_local(self.model.itemData(i)) for i in range(self.model.count())):
            self.model.insertSeparator(self.model.count())
        self.model.addItem(f"Local · {local_display_name(model_id[len(LOCAL_PREFIX):])}", model_id)

    def refresh_local(self, quiet=True):
        if not self.cfg.get("comfy_enabled"):
            if not quiet:
                self.win.error("Local engine is off", "Turn it on in Settings → Local engine and enter "
                               "your ComfyUI address.")
            return
        url = self.cfg.get("comfy_url", COMFY_DEFAULT_URL)
        w = CallWorker(comfy_models, url)
        self._local_worker = w
        w.result.connect(lambda res: self.set_local_models(res, quiet))
        w.failed.connect(lambda m: None if quiet else self.win.error("Local engine", m))
        w.start()

    def set_local_models(self, res: dict, quiet=True):
        self.local_models = res
        cur = self.model.currentData()
        self.model.blockSignals(True)
        for i in reversed(range(self.model.count())):
            if is_local(self.model.itemData(i)) or (self.model.itemData(i) is None and i > 0
                                                     and self.model.itemText(i) == ""):
                self.model.removeItem(i)
        for ck in res.get("checkpoints", []):
            self.add_local_placeholder(LOCAL_PREFIX + ck)
        if is_local(cur) and self.model.findData(cur) < 0:
            self.add_local_placeholder(cur)          # keep the selection even if it vanished
        idx = self.model.findData(cur)
        self.model.setCurrentIndex(max(idx, 0))
        self.model.blockSignals(False)
        for r in self.loras:
            r.set_names(res.get("loras", []))
        if not quiet:
            self.win.flash(f"Local engine: {len(res.get('checkpoints', []))} checkpoint(s), "
                           f"{len(res.get('loras', []))} LoRA(s).")
        self.on_model_changed()

    def add_lora(self, name: str = "") -> LoraRow:
        row = LoraRow(self.local_models.get("loras", []), self.remove_lora, self.lora_triggers,
                      self.cfg.get("lora_meta", {}))
        if name:
            row.set_name(name)
        self.loras.append(row)
        self.lora_list.addWidget(row)
        return row

    def remove_lora(self, row):
        self.loras.remove(row)
        row.setParent(None)
        row.deleteLater()

    def lora_triggers(self, row):
        m = (self.cfg.get("lora_meta", {}) or {}).get(row.name()) or {}
        words = [w for w in m.get("triggers", []) if w.lower() not in self.prompt.toPlainText().lower()]
        if not words:
            self.win.flash("Its trigger words are already in the prompt." if m.get("triggers") else
                           "No trigger words known for this LoRA.")
            return
        text = self.prompt.toPlainText().rstrip().rstrip(",")
        self.prompt.setPlainText((text + ", " if text else "") + ", ".join(words))

    def base_model_guess(self) -> str:
        name = (self.model.currentData() or "").lower()
        for key, label in (("pony", "Pony"), ("illustrious", "Illustrious"), ("noob", "NoobAI"),
                           ("flux", "Flux.1 D"), ("sd15", "SD 1.5"), ("1.5", "SD 1.5"), ("xl", "SDXL 1.0")):
            if key in name:
                return label
        return "Illustrious" if is_local(name) else "Any"

    def browse_civitai(self):
        dlg = CivitaiDialog(self.win, self.base_model_guess())
        dlg.exec()
        if dlg.downloaded:
            for d in dlg.downloaded:
                if d["file"] not in self.local_models.setdefault("loras", []):
                    self.local_models["loras"].append(d["file"])
            for r in self.loras:
                r.meta = self.cfg.get("lora_meta", {})
                r.set_names(self.local_models["loras"])
            for d in dlg.downloaded:
                self.add_lora(d["file"])
            self.refresh_local(quiet=True)

    # ---- references (NovelAI)
    def add_reference_file(self):
        fns, _ = QFileDialog.getOpenFileNames(self, "Choose reference images", str(self.output_dir()),
                                              "Images (*.png *.jpg *.jpeg *.webp *.bmp)")
        for fn in fns:
            try:
                self.add_reference(Path(fn).read_bytes(), Path(fn).name)
            except OSError as e:
                self.win.error("Couldn't open image", str(e))

    def add_reference(self, data: bytes, source: str):
        mode = self.ref_mode.currentData()
        if len(self.refs) >= MAX_REFS[mode]:
            self.win.flash(f"Up to {MAX_REFS[mode]} references here.")
            return
        try:
            row = RefRow(data, source, self.remove_reference, self.update_cost)
        except ApiError as e:
            self.win.error("Can't use that image", str(e))
            return
        row.set_mode(mode)
        self.refs.append(row)
        self.ref_list.addWidget(row)
        self.refresh_refs()
        self.win.flash("Reference added." + ("" if self.refs_supported() else
                                            " It'll be used when you pick a V4.5 or V5 model."))

    def remove_reference(self, row):
        self.refs.remove(row)
        row.setParent(None)
        row.deleteLater()
        self.refresh_refs()

    def refs_supported(self) -> bool:
        m = self.model.currentData() or ""
        return supports_precise(m) if self.ref_mode.currentData() == "precise" else supports_vibe(m)

    def refresh_refs(self, *_):
        mode = self.ref_mode.currentData()
        m = self.model.currentData() or ""
        for r in self.refs:
            r.set_mode(mode)
            r.set_v5(is_v5(m))
        if not self.refs_supported():
            where = "V4.5 and V5 models" if mode == "precise" else "V4 and V4.5 models"
            note = (f"⚠ Only works with {where} — NovelAI hasn't added it to "
                    f"{'V5' if is_v5(m) else 'this model'} yet. "
                    + ("These references are ignored until you switch." if self.refs else ""))
        elif mode == "precise" and is_v5(m):
            note = (f"Copies a character, a style, an outfit, or any mix. Strength goes up to 5: raise it if a "
                    f"style isn't coming through. About {PRECISE_COST} Anlas per image for each reference.")
        elif mode == "precise":
            outfit = any(r.kind.currentData() == "costume" for r in self.refs)
            note = (f"Copies a character, a style, or both. Adds about {PRECISE_COST} Anlas per image for each "
                    "reference. Several character references blend into one person."
                    + (" Outfit references only work on V5, so they're left out here." if outfit else ""))
        else:
            note = (f"Borrows colours, mood and style. Each new image costs {VIBE_ENCODE_COST} Anlas to encode "
                    "once; after that it's free.")
        self.ref_note.setText(note)
        self.ref_add.setEnabled(len(self.refs) < MAX_REFS[mode])
        self.update_cost()

    def refs_payload(self) -> dict | None:
        if not self.refs or not self.refs_supported():
            return None
        model = self.model.currentData() or ""
        items = [it for it in (r.payload_item(model) for r in self.refs) if it]
        return {"mode": self.ref_mode.currentData(), "items": items} if items else None

    def refs_summary(self) -> dict | None:
        refs = self.refs_payload()
        if not refs:
            return None
        new = 0
        if refs["mode"] == "vibe":
            model = self.model.currentData()
            new = sum(not vibe_is_cached(it["image"], it["info"], model) for it in refs["items"])
        return {"mode": refs["mode"], "count": len(refs["items"]), "new_vibes": new}

    def use_current_as_reference(self):
        if self.current_bytes:
            self.add_reference(self.current_bytes, f"seed {self.current_seed}")

    def on_preset_changed(self):
        w, h = self.size_preset.currentData()
        if w and h:
            self.width_.blockSignals(True)
            self.height_.blockSignals(True)
            self.width_.setValue(w)
            self.height_.setValue(h)
            self.width_.blockSignals(False)
            self.height_.blockSignals(False)

    def on_dims_edited(self):
        w, h = self.width_.value(), self.height_.value()
        self.size_preset.blockSignals(True)
        idx = next((i for i, (_, pw, ph) in enumerate(SIZE_PRESETS) if (pw, ph) == (w, h)),
                   len(SIZE_PRESETS) - 1)
        self.size_preset.setCurrentIndex(idx)
        self.size_preset.blockSignals(False)

    def add_character(self) -> CharacterRow:
        if len(self.characters) >= 6:
            self.win.flash("Up to 6 characters are supported here.")
            return self.characters[-1]
        row = CharacterRow(self.remove_character)
        model_fn = self.tag_model
        TagCompleter(self.win, row.prompt, model_fn)
        TagCompleter(self.win, row.uc, model_fn)
        self.characters.append(row)
        self.char_list.addWidget(row)
        return row

    def remove_character(self, row):
        self.characters.remove(row)
        row.setParent(None)
        row.deleteLater()

    def reuse_seed(self):
        if self.current_seed is not None:
            self.seed.setText(str(self.current_seed))

    # ---- base image (img2img)
    def _slider_pair(self, lo, hi, default, tip):
        row = QWidget()
        lay = QHBoxLayout(row)
        lay.setContentsMargins(0, 0, 0, 0)
        slider = QSlider(Qt.Horizontal)
        slider.setRange(int(lo * 100), int(hi * 100))
        spin = QDoubleSpinBox()
        spin.setRange(lo, hi)
        spin.setSingleStep(0.01)
        spin.setDecimals(2)
        spin.setFixedWidth(78)
        slider.valueChanged.connect(lambda v: spin.setValue(v / 100))
        spin.valueChanged.connect(lambda v: slider.setValue(round(v * 100)))
        spin.setValue(default)
        slider.setValue(round(default * 100))
        for w in (row, slider, spin):
            w.setToolTip(tip)
        lay.addWidget(slider, 1)
        lay.addWidget(spin)
        spin._slider = slider
        return spin, row

    def refresh_base_ui(self):
        has = self.base is not None
        for w in (self.strength, self.noise, self.strength._slider, self.noise._slider, self.base_clear):
            w.setEnabled(has)
        if has:
            pix = QPixmap()
            pix.loadFromData(self.base["data"])
            self.base_thumb.setPixmap(pix.scaled(72, 72, Qt.KeepAspectRatio, Qt.SmoothTransformation))
            self.base_info.setText(f"{self.base['w']}×{self.base['h']} · {self.base['source']}\n"
                                   "Generate will now work from this image.")
        else:
            self.base_thumb.clear()
            self.base_thumb.setText("—")
            self.base_info.setText("No base image. Click “Use as base” under any generated image "
                                   "(or right-click it), or load one from a file.")
        self.update_cost()

    def set_base(self, data: bytes, source: str):
        img = QImage()
        if not img.loadFromData(data):
            self.win.error("Can't use that image", "The file couldn't be read as an image.")
            return
        w, h = img.width(), img.height()
        # keep within NovelAI's sizes: ≤ 2048 a side, ≤ 1536×2048 area, multiples of 64
        f = min(1.0, 2048 / max(w, h), (1536 * 2048 / (w * h)) ** 0.5)
        w, h = max(64, int(w * f) // 64 * 64), max(64, int(h * f) // 64 * 64)
        self.base = {"data": data, "w": w, "h": h, "source": source}
        # Generate at the base's size, like NovelAI's site does.
        for sb, v in ((self.width_, w), (self.height_, h)):
            sb.blockSignals(True)
            sb.setValue(v)
            sb.blockSignals(False)
        self.on_dims_edited()
        self.refresh_base_ui()
        self.win.flash(f"Base image set ({w}×{h}). Adjust Strength/Noise, then Generate.")

    def use_current_as_base(self):
        if not self.current_bytes:
            return
        info = getattr(self, "current_info", {}) or {}
        self.set_base(self.current_bytes, f"seed {info.get('seed', self.current_seed)}")

    def load_base_file(self):
        fn, _ = QFileDialog.getOpenFileName(self, "Choose a base image", str(self.output_dir()),
                                            "Images (*.png *.jpg *.jpeg *.webp *.bmp)")
        if fn:
            try:
                self.set_base(Path(fn).read_bytes(), Path(fn).name)
            except OSError as e:
                self.win.error("Couldn't open image", str(e))

    def clear_base(self):
        self.base = None
        self.refresh_base_ui()

    def base_payload(self, w, h) -> dict | None:
        """The base image as NovelAI wants it: an RGB PNG at exactly w×h (cover-fit + centre crop)."""
        if not self.base:
            return None
        img = QImage()
        img.loadFromData(self.base["data"])
        img = img.convertToFormat(QImage.Format_RGB888)
        if (img.width(), img.height()) != (w, h):
            img = img.scaled(w, h, Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation)
            img = img.copy((img.width() - w) // 2, (img.height() - h) // 2, w, h)
        buf = QBuffer()
        buf.open(QIODevice.WriteOnly)
        img.save(buf, "PNG")
        return {"image": base64.b64encode(bytes(buf.data())).decode("ascii"),
                "strength": self.strength.value(), "noise": self.noise.value()}

    def image_menu(self, widget, pos):
        """Right-click menu for the viewer and thumbnails."""
        if widget is not self.view:
            item = widget.itemAt(pos)
            if item is None:
                return
            widget.setCurrentItem(item)
        if not self.current_bytes:
            return
        m = QMenu(self)
        m.addAction("Use as base image (img2img)", self.use_current_as_base)
        m.addAction("Use as reference (Precise / Vibe)", self.use_current_as_reference)
        m.addAction("Reuse seed", self.reuse_seed)
        m.addSeparator()
        self.fill_image_menu(m)
        m.addSeparator()
        m.addAction("Copy", self.copy_image)
        m.addAction("Save as…", self.save_as)
        m.exec(widget.mapToGlobal(pos))

    def fill_image_menu(self, m: QMenu):
        if m is self.more_menu:
            m.clear()
        if not self.current_bytes:
            return
        m.addAction("Send to Stitch", self.send_to_stitch)
        batch = self.batches.get(getattr(self, "current_batch_id", None))
        if batch and len(batch["images"]) > 1:
            m.addAction(f"Send whole batch to Stitch ({len(batch['images'])})", self.send_batch_to_stitch)
        m.addAction("Make 3D model (Meshy)…", self.send_to_3d)
        if batch and len(batch["images"]) > 1:
            m.addAction(f"Make 3D model from the batch as views ({min(4, len(batch['images']))})",
                        self.send_batch_to_3d)
        m.addAction("Upload to DeviantArt…", self.upload_da)
        self.win.add_phone_menu(m, self.phone_files, batch_files=self.phone_batch_files
                                if batch and len(batch["images"]) > 1 else None)

    def phone_files(self) -> list[str]:
        im = self._current_image()
        if not im:
            return []
        return [im["path"] if im.get("path") and Path(im["path"]).exists()
                else share_temp_file(im["data"], f"novelai_{im['seed']}")]

    def phone_batch_files(self) -> list[str]:
        batch = self.batches.get(getattr(self, "current_batch_id", None)) or {"images": []}
        return [im["path"] if im.get("path") and Path(im["path"]).exists()
                else share_temp_file(im["data"], f"novelai_{im['seed']}") for im in batch["images"]]

    def _current_image(self):
        batch = self.batches.get(getattr(self, "current_batch_id", None))
        if not batch or not batch["images"]:
            return None
        return batch["images"][min(batch.get("selected", 0), len(batch["images"]) - 1)]

    def send_to_stitch(self):
        if self.current_bytes:
            self.win.stitch_tab.add_image(self.current_bytes, f"seed {self.current_seed}")
            self.win.flash(f"Added to Stitch — {self.win.stitch_tab.list.count()} image(s) there (F4).")

    def open_tag_browser(self):
        if getattr(self, "_tag_browser", None) is None:
            self._tag_browser = TagBrowser(self)
        self._tag_browser.show()
        self._tag_browser.raise_()
        self._tag_browser.activateWindow()

    def prompt_editors(self) -> list:
        eds = [self.prompt, self.negative]
        for r in getattr(self, "characters", []):
            eds += [getattr(r, "prompt", None), getattr(r, "uc", None)]
        return [e for e in eds if e is not None]

    def send_to_3d(self):
        if self.current_bytes:
            title = " ".join(self.prompt.toPlainText().replace(",", " ").split()[:5])
            self.win.threed_tab.set_image(self.current_bytes, title)
            self.win.tabs.setCurrentWidget(self.win.threed_tab)

    def send_batch_to_3d(self):
        batch = self.batches.get(getattr(self, "current_batch_id", None))
        if not batch:
            return
        sel = batch.get("selected", 0)
        imgs = [batch["images"][sel]["data"]] + [im["data"] for i, im in enumerate(batch["images"]) if i != sel]
        title = " ".join(self.prompt.toPlainText().replace(",", " ").split()[:5])
        self.win.threed_tab.set_views(imgs[:4], title)
        self.win.tabs.setCurrentWidget(self.win.threed_tab)
        self.win.flash("The image you were looking at is the front view; the others fill views 2–4.")

    def send_batch_to_stitch(self):
        batch = self.batches.get(getattr(self, "current_batch_id", None))
        if not batch:
            return
        for im in batch["images"]:
            self.win.stitch_tab.add_image(im["data"], f"seed {im['seed']}")
        self.win.flash(f"Added {len(batch['images'])} images to Stitch (F4).")

    def upload_da(self):
        if not self.current_bytes:
            return
        tags = [t.strip() for t in self.prompt.toPlainText().replace("\n", ",").split(",")]
        tags = [t.replace(" ", "_") for t in tags if t and "::" not in t][:8] + ["novelai", "aiart"]
        DeviantArtUploadDialog(self.win, self.current_bytes, f"novelai_{self.current_seed}.png",
                               suggested_tags=", ".join(tags)).exec()

    # ---- cost
    def effective_settings(self):
        """Width, height and steps actually sent (after the Opus free-limit caps)."""
        if is_local(self.model.currentData()):
            return self.width_.value() // 8 * 8, self.height_.value() // 8 * 8, self.steps.value()
        w, h = self.width_.value() // 64 * 64, self.height_.value() // 64 * 64
        steps = self.steps.value()
        if self.opus_free.isChecked():
            if w * h > OPUS_FREE_PIXELS:
                f = (OPUS_FREE_PIXELS / (w * h)) ** 0.5
                w, h = max(64, int(w * f) // 64 * 64), max(64, int(h * f) // 64 * 64)
            steps = min(steps, OPUS_FREE_STEPS)
        return w, h, steps

    def update_cost(self, *_):
        if self.worker and self.worker.isRunning():
            return
        w, h, steps = self.effective_settings()
        if not hasattr(self, "refs"):
            return
        est = estimate_anlas(self.model.currentData() or "", w, h, steps, self.count.value(),
                             self.win.account_data,
                             self.strength.value() if self.base else None,
                             refs=None if is_local(self.model.currentData()) else self.refs_summary())
        self._estimate = est
        self.gen_btn.setText(f"Generate  ·  {est['label']}")
        self.gen_btn.setToolTip(est["detail"])
        balance = self.win.account_data.get("anlas") if self.win.account_data else None
        short = balance is not None and est["total"] > balance
        if bool(self.gen_btn.property("short")) != short:
            self.gen_btn.setProperty("short", short)
            self.gen_btn.style().unpolish(self.gen_btn)
            self.gen_btn.style().polish(self.gen_btn)
        if short:
            self.gen_btn.setToolTip(est["detail"] + f"\n\nYou have {balance:,} Anlas — not enough for this.")

    # ---- generation
    def generate(self):
        if self.worker and self.worker.isRunning():
            return
        local = is_local(self.model.currentData())
        token = "" if local else self.win.require_token()
        if not local and not token:
            return
        prompt = self.prompt.toPlainText().strip()
        if not prompt:
            self.win.flash("Write a prompt first.")
            return
        model = self.model.currentData()
        sampler = self.sampler.currentData()
        if sampler == "ddim_v3" and is_v4_plus(model):
            sampler = "k_euler_ancestral"
            self.win.flash("DDIM only works with V3 models — using Euler Ancestral.")
        if self.quality.isChecked() and self.quality_tags.text().strip():
            prompt = f"{prompt}, {self.quality_tags.text().strip()}"
        w, h, steps = self.effective_settings()
        base_seed = int(self.seed.text()) if self.seed.text() else None
        if base_seed is not None and base_seed > 4294967295:
            base_seed %= 4294967296
        chars = [{"prompt": r.prompt.text().strip(), "uc": r.uc.text().strip()} for r in self.characters]
        base = self.base_payload(w, h)
        refs = None if local else self.refs_payload()
        if not local and self.refs and not refs:
            self.win.flash("References left out: this model doesn't support them.")
        payloads = []
        extra_meta = ""
        if local:
            if not self.cfg.get("comfy_enabled"):
                self.win.error("Local engine is off", "Turn it on in Settings → Local engine.")
                return
            url = self.cfg.get("comfy_url", COMFY_DEFAULT_URL)
            loras = [{"name": r.name(), "strength": r.strength.value()} for r in self.loras if r.name()]
            base_png = base64.b64decode(base["image"]) if base else None
            for i in range(self.count.value()):
                seed = (base_seed + i) % 4294967296 if base_seed is not None else random.randint(0, 4294967295)
                wf = build_comfy_workflow(model[len(LOCAL_PREFIX):], loras, prompt,
                                          self.negative.toPlainText().strip(), w, h, steps,
                                          self.scale.value(), sampler, self.schedule.currentText(), seed,
                                          self.clip_skip.value(), base_name="" if base else None,
                                          denoise=base["strength"] if base else 1.0)
                payloads.append({"local": True, "url": url, "workflow": wf, "base_png": base_png,
                                 "parameters": {"seed": seed, "steps": steps}})
            if loras:
                extra_meta = " · LoRA " + ", ".join(f"{local_display_name(lo['name'])} {lo['strength']:.2f}"
                                                    for lo in loras)
        for i in range(0 if local else self.count.value()):
            seed = (base_seed + i) % 4294967296 if base_seed is not None else random.randint(0, 4294967295)
            payloads.append(build_image_payload(
                model, prompt, self.negative.toPlainText().strip(), w, h, steps,
                round(self.scale.value(), 2), round(self.rescale.value(), 2), sampler,
                self.schedule.currentText(), seed, self.variety.isChecked(),
                chars if is_v4_plus(model) else [], base=base))
        self.update_cost()
        self.store_settings()
        self.win.cfg.save()
        self.worker = ImageWorker(token, payloads, live=self.live.isChecked(), refs=refs)
        self.worker.image.connect(self.on_image)
        self.worker.preview.connect(self.on_preview)
        self.worker.progress.connect(self.win.status)
        self.worker.failed.connect(self.on_failed)
        self.worker.finished.connect(self.on_finished)
        self.gen_btn.setEnabled(False)
        self.gen_btn.setText("Generating…")
        self.stop_btn.setEnabled(True)
        self._dims = (w, h)
        self._batch = {"id": len(self.batches) + 1, "images": [], "item": None, "selected": 0,
                       "size": len(payloads),
                       "meta": f"{self.model.currentText()} · {w}×{h} · {steps} steps" + (
                           f" · img2img (strength {base['strength']:.2f}"
                           + (")" if local else f", noise {base['noise']:.2f})") if base else "")
                       + extra_meta + (f" · {len(refs['items'])} {'vibe' if refs['mode'] == 'vibe' else 'reference'}(s)"
                                       if refs else ""),
                       "estimate": self._estimate["label"]}
        self._anlas_before = None if local else (self.win.account_data or {}).get("anlas")
        self.step_bar.setRange(0, steps)
        self.step_bar.setValue(0)
        self._step_label = "Waiting for ComfyUI…" if local else "Waiting for NovelAI…"
        self.step_bar.setFormat(self._step_label)
        self.step_bar.setVisible(True)
        self.win.busy("image", True)
        self._t0 = self._t_img = time.monotonic()
        if not hasattr(self, "_clock"):
            self._clock = QTimer(self, interval=100, timeout=self._tick_clock)
        self._clock.start()
        self._set_waiting(True)
        self.worker.start()

    @staticmethod
    def fmt_secs(t: float) -> str:
        return f"{t:.1f} s" if t < 60 else f"{int(t // 60)}:{t % 60:04.1f}"

    def _set_waiting(self, on: bool):
        self.view.set_waiting(on, self.fmt_secs(time.monotonic() - self._t_img) if on else "")
        self.win.busy("image_wait", on)

    def _tick_clock(self):
        """Live timers: this image, and the whole batch."""
        now = time.monotonic()
        img, tot = now - self._t_img, now - self._t0
        times = self.fmt_secs(img)
        if self._batch and self._batch["size"] > 1:
            times += f" · batch {self.fmt_secs(tot)}"
        self.step_bar.setFormat(f"{self._step_label}  ·  {times}")
        if self.view.waiting:
            self.view.set_waiting(True, self.fmt_secs(img))

    def stop(self):
        if self.worker:
            self.worker.cancelled = True
            self.win.status("Stopping…" if self.live.isChecked() else "Stopping after the current image…")

    def on_preview(self, data: bytes, step: int, total: int, idx: int):
        pix = QPixmap()
        if not pix.loadFromData(data):
            return
        self.view.set_image(pix, self._dims)
        self._enable_view_buttons(True)
        self.step_bar.setRange(0, max(total, 1))
        self.step_bar.setValue(min(step, total))
        label = f"Step {step} / {total}"
        if self._batch["size"] > 1:
            label = f"Image {idx + 1} of {self._batch['size']} · {label}"
        self._step_label = label
        self._set_waiting(False)
        self._tick_clock()
        self.info.setText("Generating…")

    def on_image(self, data: bytes, seed: int, idx: int):
        n = self._batch["size"]
        now = time.monotonic()
        secs = now - self._t_img
        self._t_img = now
        self.step_bar.setValue(self.step_bar.maximum())
        more = idx + 1 < n
        self._step_label = (f"Done · image {idx + 1} of {n} · next…" if more else
                            f"Done{f' · image {idx + 1} of {n}' if n > 1 else ''}")
        path = self.save_auto(data, seed)
        batch = self._batch
        batch["images"].append({"data": data, "seed": seed, "path": str(path) if path else "", "secs": secs})
        batch["selected"] = len(batch["images"]) - 1
        pix = QPixmap()
        pix.loadFromData(data)
        if batch["item"] is None:
            item = QListWidgetItem(badge_icon(pix, len(batch["images"]), 84), "")
            self.batches[batch["id"]] = batch
            item.setData(Qt.UserRole, batch["id"])
            batch["item"] = item
            batch["thumb"] = pix.scaled(84, 84, Qt.KeepAspectRatio, Qt.SmoothTransformation)
            self.history.insertItem(0, item)
        else:
            batch["item"].setIcon(badge_icon(batch["thumb"], len(batch["images"]), 84))
        self._update_batch_tooltip(batch)
        if self.history.currentItem() is not None and \
                self.history.currentItem().data(Qt.UserRole) == batch["id"]:
            self.show_batch(batch["item"])
        else:
            self.history.setCurrentItem(batch["item"])   # triggers show_batch
        self.win.refresh_account(quiet=True)
        if more:
            self._set_waiting(True)

    def _update_batch_tooltip(self, batch):
        seeds = [im["seed"] for im in batch["images"]]
        n = len(seeds)
        head = f"Batch of {n}" if n > 1 else "Single image"
        batch["item"].setToolTip(f"{head} · {batch['meta']}\nSeeds: {', '.join(map(str, seeds))}")

    def show_batch(self, item, _prev=None):
        if not item:
            return
        batch = self.batches.get(item.data(Qt.UserRole))
        if not batch:
            return
        images = batch["images"]
        self.batch_strip.blockSignals(True)
        self.batch_strip.clear()
        for i, im in enumerate(images):
            pix = QPixmap()
            pix.loadFromData(im["data"])
            it = QListWidgetItem(QIcon(pix.scaled(60, 60, Qt.KeepAspectRatio, Qt.SmoothTransformation)), "")
            it.setData(Qt.UserRole, (batch["id"], i))
            it.setToolTip(f"Image {i + 1} · seed {im['seed']}")
            self.batch_strip.addItem(it)
        self.batch_strip.blockSignals(False)
        multi = len(images) > 1
        self.batch_box.setVisible(multi)
        if multi:
            planned = batch["size"]
            done = f"{len(images)} of {planned}" if len(images) < planned else f"{len(images)}"
            self.batch_label.setText(f"Batch · {done} images · {batch['meta']}"
                                     + (f" · {self.fmt_secs(batch['secs'])} total" if batch.get("secs") else ""))
        sel = min(batch.get("selected", 0), len(images) - 1)
        if images:
            self._quiet = True                   # programmatic: no static burst
            self.batch_strip.setCurrentRow(sel)
            self.show_batch_image(self.batch_strip.item(sel))
            self._quiet = False

    def show_batch_image(self, item, _prev=None):
        if not item:
            return
        bid, i = item.data(Qt.UserRole)
        batch = self.batches.get(bid)
        if not batch or i >= len(batch["images"]):
            return
        user_switch = (not getattr(self, "_quiet", False) and _prev is not None
                       and batch.get("selected") != i)
        batch["selected"] = i
        if user_switch and self.cfg.get("crt_static", True):
            self.view.play_static()
        im = batch["images"][i]
        pix = QPixmap()
        pix.loadFromData(im["data"])
        self.view.set_image(pix)
        self._enable_view_buttons(True)
        self.current_bytes, self.current_seed = im["data"], im["seed"]
        pos = f"Image {i + 1} of {len(batch['images'])} · " if len(batch["images"]) > 1 else ""
        cost = batch.get("cost_text", "")
        took = ""
        if im.get("secs"):
            took = f" · took {self.fmt_secs(im['secs'])}"
            if len(batch["images"]) > 1 and batch.get("secs"):
                took += f" (batch {self.fmt_secs(batch['secs'])})"
        self.info.setText(f"{pos}Seed {im['seed']} · {batch['meta']}{took}"
                          + (f" · {cost}" if cost else "")
                          + (f"\nSaved to {im['path']}" if im["path"] else ""))
        self.save_btn.setEnabled(True)
        self.copy_btn.setEnabled(True)
        self.base_btn.setEnabled(True)
        self.more_btn.setEnabled(True)
        self.current_batch_id = bid
        self.current_info = {"seed": im["seed"], "meta": batch["meta"]}

    def _enable_view_buttons(self, on):
        for b in (self.fit_btn, self.one_btn, self.zoom_in_btn, self.zoom_out_btn):
            b.setEnabled(on)

    def on_zoom_changed(self, z):
        self.zoom_label.setText(f"{z * 100:.0f}%" if self.view.has_image else "")
        self.fit_btn.setDown(False)

    def on_failed(self, msg):
        if not self.view.has_image:
            self.view.set_goose("error")
        self.win.error("Image generation failed", msg)

    def on_finished(self):
        self.gen_btn.setEnabled(True)
        self.stop_btn.setEnabled(False)
        self.step_bar.hide()
        batch = self._batch
        if getattr(self, "_clock", None):
            self._clock.stop()
        self._set_waiting(False)
        if batch is not None:
            batch["secs"] = time.monotonic() - self._t0
        self.win.busy("image", False)
        if batch and batch["images"]:
            self.win.mascot("done", 6)
        elif not self.view.has_image and self.view.goose_state == "work":
            self.view.set_goose("idle")
        # If we stopped mid-preview, put the last finished image back.
        cur = self.history.currentItem()
        if cur:
            self.show_batch(cur)
        elif batch and not batch["images"]:
            self.view.clear_image()
            self._enable_view_buttons(False)
            self.zoom_label.setText("")
        self.update_cost()
        self.win.status("Ready.")
        # Report what the batch actually cost, from the balance before and after.
        before = self._anlas_before
        if batch and batch["images"] and before is not None:
            def done(info, batch=batch, before=before):
                used = before - info["anlas"]
                batch["cost_text"] = ("no Anlas used" if used <= 0 else f"used {used:,} Anlas")
                self.win.flash(f"Finished — {batch['cost_text']} (estimate was {batch['estimate']}).")
                cur = self.history.currentItem()
                if cur is not None and cur.data(Qt.UserRole) == batch["id"]:
                    self.show_batch_image(self.batch_strip.currentItem() or
                                          self._single_item(batch))
            self.win.refresh_account(quiet=True, then=done)

    def _single_item(self, batch):
        it = QListWidgetItem()
        it.setData(Qt.UserRole, (batch["id"], batch.get("selected", 0)))
        return it

    # ---- output
    def output_dir(self) -> Path:
        d = self.cfg.get("output_dir")
        if not d:
            pics = QStandardPaths.writableLocation(QStandardPaths.PicturesLocation) or str(Path.home() / "Pictures")
            d = str(Path(pics) / "NovelAI")
        return Path(d)

    def save_auto(self, data: bytes, seed: int):
        if not self.cfg.get("autosave", True):
            return None
        try:
            d = self.output_dir()
            d.mkdir(parents=True, exist_ok=True)
            ext = image_ext(data)
            path = d / f"{time.strftime('%Y%m%d-%H%M%S')}_{seed}.{ext}"
            n = 1
            while path.exists():
                path = d / f"{time.strftime('%Y%m%d-%H%M%S')}_{seed}_{n}.{ext}"
                n += 1
            path.write_bytes(data)
            return path
        except OSError as e:
            self.win.flash(f"Couldn't auto-save image: {e}")
            return None

    def save_as(self):
        if not self.current_bytes:
            return
        fn, _ = QFileDialog.getSaveFileName(self, "Save image", str(self.output_dir() / f"novelai_{self.current_seed}.png"),
                                            "PNG image (*.png)")
        if fn:
            Path(fn).write_bytes(self.current_bytes)
            self.win.flash(f"Saved {fn}")

    def copy_image(self):
        if self.current_bytes:
            pix = QPixmap()
            pix.loadFromData(self.current_bytes)
            QGuiApplication.clipboard().setPixmap(pix)
            self.win.flash("Image copied to clipboard.")

    def open_folder(self):
        d = self.output_dir()
        d.mkdir(parents=True, exist_ok=True)
        QDesktopServices.openUrl(QUrl.fromLocalFile(str(d)))


# ----------------------------------------------------------------------------
# Text settings shared by Story and Chat
# ----------------------------------------------------------------------------

class TextSettings(QGroupBox):
    def __init__(self, title, cfg_key, cfg, defaults):
        super().__init__(title)
        self.cfg_key, self.cfg = cfg_key, cfg
        s = {**defaults, **cfg.get(cfg_key, {})}
        lay = QFormLayout(self)
        self.max_tokens = QSpinBox()
        self.max_tokens.setRange(1, 2048)
        self.max_tokens.setValue(s["max_tokens"])
        self.temperature = QDoubleSpinBox()
        self.temperature.setRange(0, 2)
        self.temperature.setSingleStep(0.05)
        self.temperature.setValue(s["temperature"])
        self.top_p = QDoubleSpinBox()
        self.top_p.setRange(0, 1)
        self.top_p.setSingleStep(0.01)
        self.top_p.setValue(s["top_p"])
        self.top_k = QSpinBox()
        self.top_k.setRange(0, 500)
        self.top_k.setSpecialValueText("off")
        self.top_k.setValue(s["top_k"])
        self.min_p = QDoubleSpinBox()
        self.min_p.setRange(0, 1)
        self.min_p.setDecimals(3)
        self.min_p.setSingleStep(0.01)
        self.min_p.setValue(s["min_p"])
        self.freq = QDoubleSpinBox()
        self.freq.setRange(-2, 2)
        self.freq.setSingleStep(0.05)
        self.freq.setValue(s["frequency_penalty"])
        self.pres = QDoubleSpinBox()
        self.pres.setRange(-2, 2)
        self.pres.setSingleStep(0.05)
        self.pres.setValue(s["presence_penalty"])
        lay.addRow("Max tokens", self.max_tokens)
        lay.addRow("Temperature", self.temperature)
        lay.addRow("Top-p", self.top_p)
        lay.addRow("Top-k", self.top_k)
        lay.addRow("Min-p", self.min_p)
        lay.addRow("Frequency penalty", self.freq)
        lay.addRow("Presence penalty", self.pres)

    def values(self) -> dict:
        v = {
            "max_tokens": self.max_tokens.value(),
            "temperature": round(self.temperature.value(), 3),
            "top_p": round(self.top_p.value(), 3),
            "min_p": round(self.min_p.value(), 3),
            "frequency_penalty": round(self.freq.value(), 3),
            "presence_penalty": round(self.pres.value(), 3),
        }
        if self.top_k.value() > 0:
            v["top_k"] = self.top_k.value()
        return v

    def store(self):
        v = self.values()
        v.setdefault("top_k", 0)
        self.cfg.set(self.cfg_key, v)


def model_combo(cfg, key) -> QComboBox:
    cb = QComboBox()
    cb.setEditable(True)
    cb.setToolTip("Text model. Click Refresh to load the list from NovelAI; you can also type an id.")
    for m in cfg.get("text_models", FALLBACK_TEXT_MODELS):
        cb.addItem(m)
    saved = cfg.get(key)
    if saved:
        cb.setCurrentText(saved)
    return cb


# ----------------------------------------------------------------------------
# Story tab
# ----------------------------------------------------------------------------

# ----------------------------------------------------------------------------
# Scenarios (story starters) and Text Adventure input
# ----------------------------------------------------------------------------

GENRES = ["fantasy", "science fiction", "mystery", "horror", "romance", "thriller", "comedy", "cosy fantasy",
          "cyberpunk", "post-apocalyptic", "historical", "slice of life", "noir", "fairy tale", "space opera",
          "gothic", "adventure", "western", "superhero", "retro sci-fi"]
STORY_TAGS = ["magic", "dragons", "found family", "slow-burn", "heist", "time travel", "robots", "small town",
              "court intrigue", "haunted house", "road trip", "secret identity", "detective", "pirates",
              "coming-of-age", "isolation", "rivals to friends", "monster hunting", "space station", "1950s",
              "atompunk", "gardening", "cooking", "trains", "lighthouse", "letters", "survival", "academia"]

_PLACEHOLDER = re.compile(r"\$\{(\d*)#?([^\[\]{}:$]+?)(?:\[([^\]]*)\]([^:{}]*))?(?::([^{}]*))?\}")


def scenario_placeholders(sc: dict) -> list[dict]:
    """Every ${…} placeholder in a scenario, in display order: key, default, title, description."""
    found: dict[str, dict] = {}
    texts = [sc.get("prompt", ""), sc.get("memory", ""), sc.get("authorsNote", "")]
    toc = [ln for ln in sc.get("prompt", "").split("\n") if ln.startswith("%{")]
    texts = ["\n".join(ln.replace("%{", "${", 1) for ln in toc)] + texts
    n = 0
    for t in texts:
        for m in _PLACEHOLDER.finditer(t):
            order, key, default, title, desc = m.groups()
            key = key.strip()
            n += 1
            p = found.get(key)
            if p is None:
                p = found[key] = {"key": key, "default": "", "title": "", "description": "",
                                  "order": int(order) if order else 1000 + n}
            if default is not None and not p["default"]:
                p["default"] = default
            if title and title.strip() and not p["title"]:
                p["title"] = title.strip()
            if desc and desc.strip() and not p["description"]:
                p["description"] = desc.strip()
            if order and p["order"] >= 1000:
                p["order"] = int(order)
    for p in sc.get("placeholders") or []:     # NovelAI .scenario files list them separately too
        key = str(p.get("key", "")).strip()
        if key and key not in found:
            found[key] = {"key": key, "default": p.get("defaultValue", ""), "title": p.get("description", ""),
                          "description": p.get("longDescription", ""), "order": int(p.get("order") or 1000)}
    return sorted(found.values(), key=lambda p: p["order"])


def fill_placeholders(text: str, values: dict[str, str]) -> str:
    lines = [ln for ln in text.split("\n")]
    while lines and lines[0].startswith("%{"):    # table of contents lines vanish
        lines.pop(0)
    text = "\n".join(lines)
    return _PLACEHOLDER.sub(lambda m: values.get(m.group(2).strip(), m.group(3) or ""), text)


def scenario_from_novelai(obj: dict) -> dict:
    """Converts a NovelAI .scenario export into Gerät's scenario shape."""
    ctx = obj.get("context") or []
    memory = ctx[0].get("text", "") if len(ctx) > 0 and isinstance(ctx[0], dict) else ""
    note = ctx[1].get("text", "") if len(ctx) > 1 and isinstance(ctx[1], dict) else ""
    tags = [str(t) for t in obj.get("tags") or []]
    prefix = str((obj.get("settings") or {}).get("prefix", ""))
    adventure = "textadventure" in prefix.replace("_", "") or any(t.lower() in ("text adventure", "textadventure")
                                                                    for t in tags)
    return {"title": obj.get("title") or "Imported scenario", "author": obj.get("author", ""),
            "description": obj.get("description", ""), "prompt": obj.get("prompt", ""),
            "memory": obj.get("memory", memory), "authorsNote": obj.get("authorsNote", note),
            "tags": [t for t in tags if t.lower() not in ("text adventure", "textadventure")],
            "genre": obj.get("genre", ""), "mode": "adventure" if adventure else "story",
            "placeholders": obj.get("placeholders") or []}


def load_scenario_file(path: Path) -> dict:
    obj = json.loads(Path(path).read_text("utf-8"))
    if isinstance(obj, list):
        obj = obj[0] if obj else {}
    if "context" in obj or "scenarioVersion" in obj:
        return scenario_from_novelai(obj)
    if "prompt" not in obj:
        raise ValueError("That file doesn't look like a scenario.")
    return obj


def builtin_scenarios() -> list[dict]:
    try:
        items = json.loads((resource_dir() / "scenarios" / "builtin.json").read_text("utf-8"))
    except (OSError, ValueError):
        return []
    for s in items:
        s["source"] = "builtin"
    return items


def user_scenarios_dir() -> Path:
    return config_dir() / "scenarios"


def user_scenarios() -> list[dict]:
    out = []
    d = user_scenarios_dir()
    if d.is_dir():
        for f in sorted(d.glob("*")):
            if f.suffix.lower() in (".json", ".scenario"):
                try:
                    s = load_scenario_file(f)
                    s["source"] = str(f)
                    out.append(s)
                except (OSError, ValueError):
                    continue
    return out


def adventure_action(kind: str, text: str) -> str:
    """Turns a Do / Say / Story input into a NovelAI text-adventure line (starting with '> ')."""
    t = " ".join(text.strip().split())
    if not t:
        return ""
    if kind == "story":
        return f"> {t}"
    if kind == "say":
        t = t.strip('"“”')
        end = t[-1]
        verb = "ask" if end == "?" else "yell" if end == "!" else "say"
        if end not in ".?!":
            t += "."
        return f'> You {verb}, "{t[0].upper()}{t[1:]}"'
    low = t.lower()
    for lead in ("you ", "i "):
        if low.startswith(lead):
            t = t[len(lead):]
            break
    if t[-1] not in ".?!":
        t += "."
    return f"> You {t[0].lower() + t[1:] if not t[:2].isupper() else t}"


def attg_line(genre: str, tags: list[str]) -> str:
    """NovelAI's recommended header for Memory: [ Tags: …; Genre: … ]."""
    parts = []
    if tags:
        parts.append("Tags: " + ", ".join(tags))
    if genre.strip():
        parts.append("Genre: " + genre.strip())
    return f"[ {'; '.join(parts)} ]" if parts else ""


def split_tags(text: str) -> list[str]:
    return [t.strip() for t in text.replace(";", ",").split(",") if t.strip()]


class ScenarioCard(QFrame):
    """One scenario in the start page: title, author, tags, description, ▶."""
    chosen = Signal(dict)

    def __init__(self, sc: dict | None, more: bool = False):
        super().__init__()
        self.sc = sc
        self.setObjectName("scenarioCard")
        self.setCursor(Qt.PointingHandCursor)
        self.setMinimumHeight(150)
        lay = QVBoxLayout(self)
        lay.setContentsMargins(12, 10, 12, 10)
        if more:
            lay.addStretch(1)
            t = QLabel(heading_text("View all scenarios"))
            t.setObjectName("scenarioTitle")
            t.setAlignment(Qt.AlignCenter)
            lay.addWidget(t)
            sub = QLabel("Browse, search and import")
            sub.setObjectName("dim")
            sub.setAlignment(Qt.AlignCenter)
            lay.addWidget(sub)
            lay.addStretch(1)
            return
        top = QHBoxLayout()
        title = QLabel(sc.get("title", "Untitled"))
        title.setObjectName("scenarioTitle")
        title.setWordWrap(True)
        top.addWidget(title, 1)
        play = QToolButton()
        play.setText("▶")
        play.setToolTip("Start this scenario")
        play.clicked.connect(lambda: self.chosen.emit(self.sc))
        top.addWidget(play, 0, Qt.AlignTop)
        lay.addLayout(top)
        by = QLabel("by " + (sc.get("author") or "unknown") + ("  ·  your scenario" if sc.get("source") not in (None, "builtin") else ""))
        by.setObjectName("dim")
        lay.addWidget(by)
        chips = ["Text adventure" if sc.get("mode") == "adventure" else "Storyteller"]
        if sc.get("genre"):
            chips.append(sc["genre"])
        chips += list(sc.get("tags") or [])[:4]
        tl = QLabel("  ".join(f"[{c}]" if T["retro"] else c for c in chips))
        tl.setObjectName("scenarioTags")
        tl.setWordWrap(True)
        lay.addWidget(tl)
        d = QLabel(sc.get("description") or sc.get("prompt", "")[:200])
        d.setWordWrap(True)
        d.setAlignment(Qt.AlignTop | Qt.AlignLeft)
        lay.addWidget(d, 1)

    def mouseReleaseEvent(self, e):
        if e.button() == Qt.LeftButton:
            self.chosen.emit(self.sc or {})


def start_page_qss() -> str:
    acc = T["text"] if T["retro"] else T["accent"]
    radius = "0px" if T["retro"] or T.get("style") in ("metro", "soviet") else "10px"
    return f"""
QFrame#scenarioCard, QFrame#modeCard {{ border: 1px solid {T['faint']}; border-radius: {radius}; background: {T['panel']}; }}
QFrame#scenarioCard:hover, QFrame#modeCard:hover {{ border: 1px solid {acc}; }}
QFrame#modeCard[selected="true"] {{ border: 2px solid {acc}; }}
QLabel#scenarioTitle {{ color: {T['bright']}; font-weight: 700; font-size: 15px; }}
QLabel#modeTitle {{ color: {acc}; font-weight: 700; font-size: 20px; }}
QLabel#startTitle {{ color: {acc}; font-weight: 700; font-size: 30px; }}
QLabel#scenarioTags {{ color: {T['dim']}; font-size: 12px; }}
"""


class ModeCard(QFrame):
    clicked = Signal()

    def __init__(self, icon: str, title: str, text: str):
        super().__init__()
        self.setObjectName("modeCard")
        self.setCursor(Qt.PointingHandCursor)
        self.setMinimumHeight(130)
        lay = QVBoxLayout(self)
        lay.setContentsMargins(18, 14, 18, 14)
        ic = QLabel(icon)
        ic.setStyleSheet("font-size: 26px;")
        lay.addWidget(ic)
        t = QLabel(heading_text(title))
        t.setObjectName("modeTitle")
        t.setProperty("baseText", title)
        lay.addWidget(t)
        d = QLabel(text)
        d.setWordWrap(True)
        lay.addWidget(d)
        lay.addStretch(1)

    def mouseReleaseEvent(self, e):
        if e.button() == Qt.LeftButton:
            self.clicked.emit()


class ScenarioDialog(QDialog):
    """Preview a scenario and fill in its placeholders before starting."""

    def __init__(self, parent, sc: dict):
        super().__init__(parent)
        self.sc = sc
        self.setWindowTitle(sc.get("title", "Scenario"))
        self.resize(640, 620)
        lay = QVBoxLayout(self)
        t = QLabel(sc.get("title", ""))
        t.setObjectName("scenarioTitle")
        t.setStyleSheet("font-size: 20px;")
        lay.addWidget(t)
        meta = ["Text adventure" if sc.get("mode") == "adventure" else "Storyteller"]
        if sc.get("genre"):
            meta.append(sc["genre"])
        meta += sc.get("tags") or []
        m = QLabel(" · ".join(meta) + (f"   — by {sc['author']}" if sc.get("author") else ""))
        m.setObjectName("dim")
        m.setWordWrap(True)
        lay.addWidget(m)
        if sc.get("description"):
            d = QLabel(sc["description"])
            d.setWordWrap(True)
            lay.addWidget(d)
        self.fields: dict[str, QWidget] = {}
        ph = scenario_placeholders(sc)
        if ph:
            box = QGroupBox("Make it yours")
            f = QFormLayout(box)
            for p in ph:
                long = p["key"] in ("opening",) or len(p["default"]) > 60
                w = QPlainTextEdit(p["default"]) if long else QLineEdit(p["default"])
                if long:
                    w.setMaximumHeight(90)
                if p["description"]:
                    w.setPlaceholderText(p["description"])
                    w.setToolTip(p["description"])
                f.addRow(p["title"] or p["key"], w)
                self.fields[p["key"]] = w
            lay.addWidget(box)
        lay.addWidget(labelled("Opening"))
        self.preview = QTextBrowser()
        self.preview.setPlainText(fill_placeholders(sc.get("prompt", ""), {p["key"]: p["default"] for p in ph}))
        lay.addWidget(self.preview, 1)
        for w in self.fields.values():
            (w.textChanged).connect(self.refresh)
        bb = QDialogButtonBox()
        go = bb.addButton("Start", QDialogButtonBox.AcceptRole)
        go.setObjectName("generate")
        bb.addButton(QDialogButtonBox.Cancel)
        bb.accepted.connect(self.accept)
        bb.rejected.connect(self.reject)
        lay.addWidget(bb)

    def values(self) -> dict[str, str]:
        return {k: (w.toPlainText() if isinstance(w, QPlainTextEdit) else w.text()) for k, w in self.fields.items()}

    def refresh(self):
        self.preview.setPlainText(fill_placeholders(self.sc.get("prompt", ""), self.values()))


class ScenarioBrowser(QDialog):
    """All scenarios: built-in and your own, with search and a mode filter."""

    def __init__(self, parent, scenarios: list[dict]):
        super().__init__(parent)
        self.setWindowTitle("Scenarios")
        self.resize(820, 640)
        self.scenarios = scenarios
        self.picked: dict | None = None
        self.imported = False
        lay = QVBoxLayout(self)
        row = QHBoxLayout()
        self.search = QLineEdit()
        self.search.setPlaceholderText("Search titles, tags, genres…")
        self.kind = QComboBox()
        for n, v in (("All", ""), ("Storyteller", "story"), ("Text adventure", "adventure"), ("Yours", "user")):
            self.kind.addItem(n, v)
        imp = QPushButton("Import .scenario…")
        imp.clicked.connect(self.do_import)
        folder = QPushButton("Folder")
        folder.setToolTip("Your scenarios folder: drop .scenario or .json files here")
        folder.clicked.connect(self.open_folder)
        row.addWidget(self.search, 1)
        row.addWidget(self.kind)
        row.addWidget(imp)
        row.addWidget(folder)
        lay.addLayout(row)
        self.grid_host = QWidget()
        self.grid = QGridLayout(self.grid_host)
        self.grid.setSpacing(10)
        sc = QScrollArea()
        sc.setWidgetResizable(True)
        sc.setFrameShape(QFrame.NoFrame)
        sc.setWidget(self.grid_host)
        lay.addWidget(sc, 1)
        self.setStyleSheet(start_page_qss())
        self.search.textChanged.connect(self.fill)
        self.kind.currentIndexChanged.connect(self.fill)
        self.fill()

    def fill(self, *_):
        while self.grid.count():
            w = self.grid.takeAt(0).widget()
            if w:
                w.hide()
                w.setParent(None)
                w.deleteLater()
        q = self.search.text().strip().lower()
        k = self.kind.currentData()
        shown = []
        for s in self.scenarios:
            hay = " ".join([s.get("title", ""), s.get("description", ""), s.get("genre", ""), " ".join(s.get("tags") or [])]).lower()
            if q and q not in hay:
                continue
            if k == "user" and s.get("source") == "builtin":
                continue
            if k in ("story", "adventure") and s.get("mode", "story") != k:
                continue
            shown.append(s)
        for i, s in enumerate(shown):
            c = ScenarioCard(s)
            c.chosen.connect(self.pick)
            self.grid.addWidget(c, i // 2, i % 2)
        if not shown:
            lab = QLabel("No scenarios match.")
            lab.setObjectName("dim")
            self.grid.addWidget(lab, 0, 0)
        self.grid.setRowStretch(self.grid.rowCount(), 1)

    def pick(self, sc):
        self.picked = sc
        self.accept()

    def do_import(self):
        fn, _ = QFileDialog.getOpenFileName(self, "Import a scenario", str(Path.home()),
                                            "Scenarios (*.scenario *.json);;All files (*)")
        if not fn:
            return
        try:
            sc = load_scenario_file(Path(fn))
        except (OSError, ValueError) as e:
            QMessageBox.warning(self, "Import", f"Couldn't read that scenario: {e}")
            return
        d = user_scenarios_dir()
        d.mkdir(parents=True, exist_ok=True)
        dest = d / Path(fn).name
        shutil.copy2(fn, dest)
        sc["source"] = str(dest)
        self.scenarios.insert(0, sc)
        self.imported = True
        self.kind.setCurrentIndex(0)
        self.search.clear()
        self.fill()

    def open_folder(self):
        d = user_scenarios_dir()
        d.mkdir(parents=True, exist_ok=True)
        QDesktopServices.openUrl(QUrl.fromLocalFile(str(d)))


class StoryStartPage(QWidget):
    """'Let's start writing!' — genre & tags, Storyteller or Text Adventure, and scenarios to pick from."""
    start_blank = Signal(str)       # mode
    start_scenario = Signal(dict, dict)  # scenario, placeholder values

    def __init__(self, tab: "StoryTab"):
        super().__init__()
        self.tab = tab
        outer = QVBoxLayout(self)
        outer.setContentsMargins(0, 0, 0, 0)
        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setFrameShape(QFrame.NoFrame)
        outer.addWidget(scroll)
        host = QWidget()
        scroll.setWidget(host)
        page = QVBoxLayout(host)
        page.setContentsMargins(40, 24, 40, 24)
        page.setSpacing(14)
        self.title = QLabel()
        self.title.setObjectName("startTitle")
        page.addWidget(self.title)

        gt = QGroupBox("Genre and tags")
        gl = QVBoxLayout(gt)
        hint = QLabel("Before you begin, it helps to give your story a genre and some tags. They go at the top of "
                      "Memory as [ Tags: …; Genre: … ], which tells the AI what kind of story this is.")
        hint.setWordWrap(True)
        gl.addWidget(hint)
        frow = QHBoxLayout()
        self.genre = QLineEdit()
        self.genre.setPlaceholderText("e.g. fantasy, thriller, romance")
        self.tags = QLineEdit()
        self.tags.setPlaceholderText("e.g. magic, gardening, coming-of-age")
        for label, edit, fn in (("Genre", self.genre, self.roll_genre), ("Tags", self.tags, self.roll_tags)):
            col = QVBoxLayout()
            col.addWidget(QLabel(label))
            r = QHBoxLayout()
            dice = QToolButton()
            dice.setText("🎲")
            dice.setToolTip(f"Random {label.lower()}")
            dice.clicked.connect(fn)
            r.addWidget(dice)
            r.addWidget(edit, 1)
            col.addLayout(r)
            frow.addLayout(col, 1)
        gl.addLayout(frow)
        page.addWidget(gt)

        page.addWidget(labelled("Next, what kind of experience do you want?"))
        mrow = QHBoxLayout()
        mrow.setSpacing(16)
        self.story_card = ModeCard("✎", "Storyteller", "Write alongside the AI to flesh out your writing and ideas.")
        self.adv_card = ModeCard("⚔", "Text Adventure", "Begin an AI-generated quest using words and actions: "
                                                       "Do, Say, or add to the Story.")
        self.story_card.clicked.connect(lambda: self.start_blank.emit("story"))
        self.adv_card.clicked.connect(lambda: self.start_blank.emit("adventure"))
        mrow.addWidget(self.story_card, 1)
        mrow.addWidget(self.adv_card, 1)
        page.addLayout(mrow)

        srow = QHBoxLayout()
        self.ideas = QLabel()
        self.ideas.setTextFormat(Qt.RichText)
        srow.addWidget(self.ideas, 1)
        shuffle = QPushButton("Shuffle")
        shuffle.clicked.connect(self.shuffle)
        srow.addWidget(shuffle)
        page.addLayout(srow)
        sub = QLabel("Pick a scenario that tickles your fancy; you can read it and fill in the blanks before starting.")
        sub.setObjectName("dim")
        page.addWidget(sub)
        self.cards = QGridLayout()
        self.cards.setSpacing(16)
        page.addLayout(self.cards)
        page.addStretch(1)
        self.scenarios = builtin_scenarios() + user_scenarios()
        self.restyle()
        self.shuffle()

    def restyle(self):
        self.setStyleSheet(start_page_qss())
        self.title.setText(heading_text("Let's start writing!"))
        acc = T["text"] if T["retro"] else T["accent"]
        self.ideas.setText(f"<span style='font-size:17px; font-weight:700; color:{acc}'>Can't think of any ideas?</span> "
                           f"<span style='font-size:17px; font-weight:700'>Pick one of ours to get started.</span>")

    def roll_genre(self):
        self.genre.setText(random.choice(GENRES))

    def roll_tags(self):
        self.tags.setText(", ".join(random.sample(STORY_TAGS, 3)))

    def shuffle(self):
        while self.cards.count():
            w = self.cards.takeAt(0).widget()
            if w:
                w.hide()
                w.setParent(None)
                w.deleteLater()
        pool = list(self.scenarios)
        random.shuffle(pool)
        for i, sc in enumerate(pool[:3]):
            c = ScenarioCard(sc)
            c.chosen.connect(self.open_scenario)
            self.cards.addWidget(c, i // 2, i % 2)
        more = ScenarioCard(None, more=True)
        more.chosen.connect(lambda _s: self.browse())
        self.cards.addWidget(more, 1, 1)

    def browse(self):
        dlg = ScenarioBrowser(self, list(self.scenarios))
        dlg.exec()
        if dlg.imported:
            self.scenarios = builtin_scenarios() + user_scenarios()
        if dlg.picked:
            self.open_scenario(dlg.picked)

    def open_scenario(self, sc: dict):
        if not sc:
            return
        dlg = ScenarioDialog(self, sc)
        if dlg.exec() == QDialog.Accepted:
            self.start_scenario.emit(sc, dlg.values())


class StoryTab(QWidget):
    def __init__(self, win: "MainWindow"):
        super().__init__()
        self.win, self.cfg = win, win.cfg
        self.worker: StreamWorker | None = None
        self.gen_start: int | None = None
        self.gen_len = 0
        self.file_path: str | None = self.cfg.get("story_file")
        self.action_start: int | None = None
        self.stack = QStackedWidget()
        QHBoxLayout(self).addWidget(self.stack)
        self.start_page = StoryStartPage(self)
        self.start_page.start_blank.connect(self.begin_blank)
        self.start_page.start_scenario.connect(self.begin_scenario)
        self.stack.addWidget(self.start_page)
        split = QSplitter(Qt.Horizontal)
        self.stack.addWidget(split)

        # editor
        left = QWidget()
        ll = QVBoxLayout(left)
        ll.setContentsMargins(0, 0, 0, 0)
        frow = QHBoxLayout()
        for text, slot in (("New", self.new_story), ("Open…", self.open_story), ("Save", self.save_story),
                           ("Save as…", self.save_story_as), ("Save as scenario…", self.save_as_scenario)):
            b = QPushButton(text)
            b.clicked.connect(slot)
            frow.addWidget(b)
        frow.addStretch(1)
        self.words = QLabel("")
        self.words.setObjectName("dim")
        frow.addWidget(self.words)
        ll.addLayout(frow)
        self.editor = QPlainTextEdit()
        self.editor.setPlaceholderText("Start writing your story here. Press Send (Ctrl+Enter) and the AI will continue it.")
        self.editor.setObjectName("storyEditor")
        self.editor.textChanged.connect(self.update_count)
        ll.addWidget(self.editor, 1)
        # Text Adventure input: Do / Say / Story
        self.adv_row = QWidget()
        ar = QHBoxLayout(self.adv_row)
        ar.setContentsMargins(0, 0, 0, 0)
        self.adv_kind = QComboBox()
        for n, v in (("Do", "do"), ("Say", "say"), ("Story", "story")):
            self.adv_kind.addItem(n, v)
        self.adv_kind.setToolTip("Do: an action (“open the door”) · Say: speech (“hello?”) · Story: narration, written as-is")
        self.adv_input = QLineEdit()
        self.adv_input.setPlaceholderText("What do you do?  (Enter to send — leave empty to let the story continue)")
        self.adv_input.returnPressed.connect(self.send)
        self.adv_kind.currentIndexChanged.connect(lambda _i: self.adv_input.setPlaceholderText(
            {"do": "What do you do?", "say": "What do you say?", "story": "What happens next?"}[self.adv_kind.currentData()]
            + "  (Enter to send — leave empty to let the story continue)"))
        ar.addWidget(self.adv_kind)
        ar.addWidget(self.adv_input, 1)
        ll.addWidget(self.adv_row)
        brow = QHBoxLayout()
        self.send_btn = QPushButton("Send")
        self.send_btn.setMinimumHeight(36)
        self.send_btn.setObjectName("generate")
        self.send_btn.clicked.connect(self.send)
        self.retry_btn = QPushButton("Retry")
        self.retry_btn.setToolTip("Remove the last AI continuation and generate a new one")
        self.retry_btn.clicked.connect(self.retry)
        self.undo_btn = QPushButton("Undo")
        self.undo_btn.setToolTip("Remove the last AI continuation")
        self.undo_btn.clicked.connect(self.undo_last)
        self.stop_btn = QPushButton("Stop")
        self.stop_btn.clicked.connect(self.stop)
        self.stop_btn.setEnabled(False)
        brow.addWidget(self.send_btn, 3)
        brow.addWidget(self.retry_btn)
        brow.addWidget(self.undo_btn)
        brow.addWidget(self.stop_btn)
        ll.addLayout(brow)
        split.addWidget(left)

        # side panel
        side = QWidget()
        sl = QVBoxLayout(side)
        mrow = QHBoxLayout()
        self.model = model_combo(self.cfg, "story_model")
        refresh = QToolButton()
        refresh.setText("⟳")
        refresh.setToolTip("Refresh model list from NovelAI")
        refresh.clicked.connect(self.win.refresh_text_models)
        mrow.addWidget(self.model, 1)
        mrow.addWidget(refresh)
        sl.addWidget(labelled("Model"))
        sl.addLayout(mrow)
        sl.addWidget(labelled("Mode"))
        self.mode = QComboBox()
        self.mode.addItem("Storyteller", "story")
        self.mode.addItem("Text adventure", "adventure")
        self.mode.currentIndexChanged.connect(self.apply_mode)
        sl.addWidget(self.mode)
        sl.addWidget(labelled("Genre & tags"))
        self.genre = QLineEdit()
        self.genre.setPlaceholderText("Genre, e.g. fantasy")
        self.tags = QLineEdit()
        self.tags.setPlaceholderText("Tags, comma separated")
        self.genre.setToolTip("Sent at the top of Memory as [ Tags: …; Genre: … ]")
        self.tags.setToolTip(self.genre.toolTip())
        sl.addWidget(self.genre)
        sl.addWidget(self.tags)
        sl.addWidget(labelled("Memory"))
        self.memory = QPlainTextEdit()
        self.memory.setPlaceholderText("Always sent at the top: setting, characters, style notes…")
        self.memory.setMaximumHeight(130)
        sl.addWidget(self.memory)
        sl.addWidget(labelled("Author's note"))
        self.note = QPlainTextEdit()
        self.note.setPlaceholderText("Inserted just before the latest text, e.g. 'Style: gothic, slow-burn.'")
        self.note.setMaximumHeight(80)
        sl.addWidget(self.note)
        sl.addWidget(labelled("Stop sequences"))
        self.stops = QLineEdit()
        self.stops.setPlaceholderText(r"comma separated, \n for newline (e.g. \n\n)")
        sl.addWidget(self.stops)
        self.settings = TextSettings("Generation", "story_settings", self.cfg, {
            "max_tokens": 150, "temperature": 1.0, "top_p": 0.95, "top_k": 0, "min_p": 0.05,
            "frequency_penalty": 0.0, "presence_penalty": 0.0})
        sl.addWidget(self.settings)
        sl.addStretch(1)
        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setWidget(side)
        scroll.setFrameShape(QFrame.NoFrame)
        scroll.setMinimumWidth(300)
        split.addWidget(scroll)
        split.setStretchFactor(0, 1)
        split.setSizes([850, 330])

        QShortcut(QKeySequence("Ctrl+Return"), self, activated=self.send,
                  context=Qt.WidgetWithChildrenShortcut)
        QShortcut(QKeySequence("Ctrl+S"), self, activated=self.save_story,
                  context=Qt.WidgetWithChildrenShortcut)

        st = self.cfg.get("story", {})
        self.editor.setPlainText(st.get("text", ""))
        self.memory.setPlainText(st.get("memory", ""))
        self.note.setPlainText(st.get("note", ""))
        self.stops.setText(st.get("stops", ""))
        self.genre.setText(st.get("genre", ""))
        self.tags.setText(st.get("tags", ""))
        self.mode.setCurrentIndex(1 if st.get("mode") == "adventure" else 0)
        self.apply_mode()
        self.editor.moveCursor(QTextCursor.End)
        self.stack.setCurrentIndex(1 if self.editor.toPlainText().strip() else 0)
        self.update_buttons()

    # ---- start page
    def apply_mode(self, *_):
        adv = self.mode.currentData() == "adventure"
        self.adv_row.setVisible(adv)
        self.editor.setPlaceholderText(
            "Your adventure appears here. Type an action below — Do, Say or Story — and press Enter." if adv else
            "Start writing your story here. Press Send (Ctrl+Enter) and the AI will continue it.")
        self.send_btn.setText("Send" if not adv else "Send action")

    def show_start(self):
        self.start_page.genre.setText(self.genre.text())
        self.start_page.tags.setText(self.tags.text())
        self.start_page.restyle()
        self.start_page.shuffle()
        self.stack.setCurrentIndex(0)

    def _reset_story(self, text="", memory="", note="", mode="story"):
        self.editor.setPlainText(text)
        self.memory.setPlainText(memory)
        self.note.setPlainText(note)
        self.mode.setCurrentIndex(1 if mode == "adventure" else 0)
        self.file_path = None
        self.gen_start, self.gen_len, self.action_start = None, 0, None
        self.stack.setCurrentIndex(1)
        self.editor.moveCursor(QTextCursor.End)
        self.update_buttons()
        self.store_settings()
        (self.adv_input if mode == "adventure" else self.editor).setFocus()

    def begin_blank(self, mode: str):
        self.genre.setText(self.start_page.genre.text().strip())
        self.tags.setText(self.start_page.tags.text().strip())
        self._reset_story(mode=mode)

    def begin_scenario(self, sc: dict, values: dict):
        g = self.start_page.genre.text().strip() or sc.get("genre", "")
        tags = self.start_page.tags.text().strip() or ", ".join(sc.get("tags") or [])
        self.genre.setText(g)
        self.tags.setText(tags)
        self._reset_story(fill_placeholders(sc.get("prompt", ""), values),
                          fill_placeholders(sc.get("memory", ""), values),
                          fill_placeholders(sc.get("authorsNote", ""), values), sc.get("mode", "story"))
        self.win.flash(f"Started “{sc.get('title', 'scenario')}”.")

    def save_as_scenario(self):
        from PySide6.QtWidgets import QInputDialog
        title, ok = QInputDialog.getText(self, "Save as scenario", "Scenario title", text="My scenario")
        if not ok or not title.strip():
            return
        desc, ok = QInputDialog.getText(self, "Save as scenario", "One-line description (optional)")
        if not ok:
            return
        sc = {"title": title.strip(), "author": self.cfg.get("scenario_author", ""), "description": desc.strip(),
              "mode": self.mode.currentData(), "genre": self.genre.text().strip(), "tags": split_tags(self.tags.text()),
              "memory": self.memory.toPlainText(), "authorsNote": self.note.toPlainText(),
              "prompt": self.editor.toPlainText()}
        d = user_scenarios_dir()
        d.mkdir(parents=True, exist_ok=True)
        fn = d / f"{safe_name(title, 'scenario')}.json"
        fn.write_text(json.dumps(sc, indent=1, ensure_ascii=False), "utf-8")
        self.start_page.scenarios = builtin_scenarios() + user_scenarios()
        self.win.flash(f"Saved to your scenarios ({fn.name}). It shows up on the start page.")

    def store_settings(self):
        self.cfg.set("story", {"text": self.editor.toPlainText(), "memory": self.memory.toPlainText(),
                               "note": self.note.toPlainText(), "stops": self.stops.text(),
                               "genre": self.genre.text(), "tags": self.tags.text(), "mode": self.mode.currentData()})
        self.cfg.set("story_model", self.model.currentText())
        self.cfg.set("story_file", self.file_path)
        self.settings.store()

    def update_count(self):
        t = self.editor.toPlainText()
        self.words.setText(f"{len(t.split())} words")

    def update_buttons(self):
        busy = bool(self.worker and self.worker.isRunning())
        self.send_btn.setEnabled(not busy)
        self.stop_btn.setEnabled(busy)
        has_gen = self.gen_start is not None and self.gen_len > 0
        self.retry_btn.setEnabled(not busy and has_gen)
        self.undo_btn.setEnabled(not busy and has_gen)

    def build_prompt(self) -> str:
        story = self.editor.toPlainText()
        note = self.note.toPlainText().strip()
        if note:
            lines = story.split("\n")
            insert_at = max(0, len(lines) - 3)
            lines.insert(insert_at, f"[ Author's note: {note} ]")
            story = "\n".join(lines)
        memory = self.memory.toPlainText().strip()
        tags = split_tags(self.tags.text())
        if self.mode.currentData() == "adventure" and "text adventure" not in [t.lower() for t in tags]:
            tags.append("text adventure")
        head = attg_line(self.genre.text(), tags)
        if head and "[ Tags:" not in memory and "Genre:" not in memory:
            memory = f"{head}\n{memory}".strip()
        return f"{memory}\n\n{story}" if memory else story

    def stop_list(self):
        raw = self.stops.text().strip()
        extra = ["\n>"] if self.mode.currentData() == "adventure" else []
        if not raw:
            return extra
        return (extra + [s.replace("\\n", "\n").replace("\\t", "\t") for s in raw.split(",") if s.strip()])[:4]

    def send(self):
        if self.worker and self.worker.isRunning():
            return
        token = self.win.require_token()
        if not token:
            return
        self.action_start = None
        if self.mode.currentData() == "adventure":
            action = adventure_action(self.adv_kind.currentData(), self.adv_input.text())
            if action:
                cur = QTextCursor(self.editor.document())
                cur.movePosition(QTextCursor.End)
                self.action_start = cur.position()
                existing = self.editor.toPlainText()
                lead = "" if not existing or existing.endswith("\n\n") else ("\n" if existing.endswith("\n") else "\n\n")
                cur.insertText(lead, QTextCharFormat())
                fmt = QTextCharFormat()
                fmt.setFontWeight(QFont.Bold)
                cur.insertText(action, fmt)
                cur.insertText("\n", QTextCharFormat())
                self.adv_input.clear()
        prompt = self.build_prompt()
        if not prompt.strip():
            self.win.flash("Write the start of a story first.")
            return
        body = {"model": self.model.currentText().strip(), "prompt": prompt, "stream": True,
                **self.settings.values()}
        stops = self.stop_list()
        if stops:
            body["stop"] = stops
        self.store_settings()
        self.win.cfg.save()
        cur = self.editor.textCursor()
        cur.movePosition(QTextCursor.End)
        self.gen_start = cur.position()
        self.gen_len = 0
        self.win.busy("story", True)
        self.worker = StreamWorker(token, f"{TEXT_BASE}/oa/v1/completions", body)
        self.worker.chunk.connect(self.on_chunk)
        self.worker.failed.connect(lambda m: self.win.error("Text generation failed", m))
        self.worker.status.connect(self.win.status)
        self.worker.finished.connect(self.on_finished)
        self.win.status("Writing…")
        self.worker.start()
        self.update_buttons()

    def on_chunk(self, text):
        cur = QTextCursor(self.editor.document())
        cur.movePosition(QTextCursor.End)
        fmt = QTextCharFormat()
        fmt.setForeground(self.win.ai_colour())
        cur.insertText(text, fmt)
        self.gen_len += len(text)
        self.editor.ensureCursorVisible()

    def on_finished(self):
        # reset typing format so the user's own text isn't tinted
        cur = self.editor.textCursor()
        cur.movePosition(QTextCursor.End)
        self.editor.setTextCursor(cur)
        self.editor.setCurrentCharFormat(QTextCharFormat())
        self.win.busy("story", False)
        if self.gen_len > 0:
            self.win.mascot("done", 4)
        self.win.status("Ready.")
        self.update_buttons()
        self.store_settings()

    def stop(self):
        if self.worker:
            self.worker.cancelled = True

    def _remove_last(self) -> bool:
        if self.gen_start is None or self.gen_len <= 0:
            return False
        doc_len = self.editor.document().characterCount() - 1
        if self.gen_start + self.gen_len > doc_len:
            self.gen_start, self.gen_len = None, 0
            return False
        cur = QTextCursor(self.editor.document())
        cur.setPosition(self.gen_start)
        cur.setPosition(self.gen_start + self.gen_len, QTextCursor.KeepAnchor)
        cur.removeSelectedText()
        self.gen_start, self.gen_len = None, 0
        return True

    def undo_last(self):
        start = self.action_start
        if self._remove_last() and start is not None:
            cur = QTextCursor(self.editor.document())
            cur.setPosition(start)
            cur.movePosition(QTextCursor.End, QTextCursor.KeepAnchor)
            removed = cur.selectedText()
            cur.removeSelectedText()
            line = removed.replace("\u2029", "\n").strip()
            if line.startswith("> "):    # give the action back so it can be edited
                self.adv_input.setText(line[2:].removeprefix("You ").strip())
        self.action_start = None
        self.update_buttons()

    def retry(self):
        if self._remove_last():
            keep = self.adv_input.text()
            self.adv_input.clear()      # retry continues from the same action, without adding a new one
            self.send()
            self.adv_input.setText(keep)

    # files
    def new_story(self):
        if self.editor.toPlainText().strip() and QMessageBox.question(
                self, "New story", "Start a new story? The current one is cleared (save it first if you want to keep it).") != QMessageBox.Yes:
            return
        self.editor.clear()
        self.memory.clear()
        self.note.clear()
        self.file_path = None
        self.gen_start, self.gen_len, self.action_start = None, 0, None
        self.update_buttons()
        self.store_settings()
        self.show_start()

    def open_story(self):
        fn, _ = QFileDialog.getOpenFileName(self, "Open story", str(Path.home()),
                                            "Stories (*.txt *.md *.naistory.json *.scenario);;All files (*)")
        if not fn:
            return
        try:
            raw = Path(fn).read_text("utf-8")
        except OSError as e:
            self.win.error("Couldn't open file", str(e))
            return
        if fn.endswith(".json"):
            try:
                obj = json.loads(raw)
                if "context" in obj or "scenarioVersion" in obj or ("prompt" in obj and "text" not in obj):
                    sc = load_scenario_file(Path(fn))
                    self.start_page.open_scenario(sc)
                    return
                self.editor.setPlainText(obj.get("text", ""))
                self.memory.setPlainText(obj.get("memory", ""))
                self.note.setPlainText(obj.get("note", ""))
                self.genre.setText(obj.get("genre", ""))
                self.tags.setText(obj.get("tags", ""))
                self.mode.setCurrentIndex(1 if obj.get("mode") == "adventure" else 0)
            except ValueError:
                self.editor.setPlainText(raw)
        else:
            self.editor.setPlainText(raw)
        self.file_path = fn
        self.gen_start, self.gen_len = None, 0
        self.stack.setCurrentIndex(1)
        self.update_buttons()

    def save_story(self):
        if not self.file_path:
            return self.save_story_as()
        self._write(self.file_path)

    def save_story_as(self):
        fn, _ = QFileDialog.getSaveFileName(
            self, "Save story", self.file_path or str(Path.home() / "story.txt"),
            "Plain text (*.txt);;Story with memory & note (*.naistory.json)")
        if fn:
            self.file_path = fn
            self._write(fn)

    def _write(self, fn):
        try:
            if fn.endswith(".json"):
                Path(fn).write_text(json.dumps({"text": self.editor.toPlainText(),
                                                "memory": self.memory.toPlainText(),
                                                "note": self.note.toPlainText(), "genre": self.genre.text(),
                                                "tags": self.tags.text(), "mode": self.mode.currentData()},
                                               indent=2), "utf-8")
            else:
                Path(fn).write_text(self.editor.toPlainText(), "utf-8")
            self.win.flash(f"Saved {fn}")
        except OSError as e:
            self.win.error("Couldn't save", str(e))


# ----------------------------------------------------------------------------
# Chat tab
# ----------------------------------------------------------------------------

class ChatTab(QWidget):
    def __init__(self, win: "MainWindow"):
        super().__init__()
        self.win, self.cfg = win, win.cfg
        self.worker: StreamWorker | None = None
        self.messages: list[dict] = list(self.cfg.get("chat_messages", []))
        self._render_timer = QTimer(self, singleShot=True, interval=60, timeout=self.render)

        split = QSplitter(Qt.Horizontal, self)
        QHBoxLayout(self).addWidget(split)

        left = QWidget()
        ll = QVBoxLayout(left)
        ll.setContentsMargins(0, 0, 0, 0)
        self.view = QTextBrowser()
        self.view.setOpenExternalLinks(True)
        ll.addWidget(self.view, 1)
        self.input = QPlainTextEdit()
        self.input.setPlaceholderText("Message… (Ctrl+Enter to send)")
        self.input.setMaximumHeight(110)
        ll.addWidget(self.input)
        brow = QHBoxLayout()
        self.send_btn = QPushButton("Send")
        self.send_btn.setMinimumHeight(34)
        self.send_btn.setObjectName("generate")
        self.send_btn.clicked.connect(self.send)
        self.regen_btn = QPushButton("Regenerate")
        self.regen_btn.clicked.connect(self.regenerate)
        self.stop_btn = QPushButton("Stop")
        self.stop_btn.clicked.connect(self.stop)
        self.clear_btn = QPushButton("Clear chat")
        self.clear_btn.clicked.connect(self.clear)
        brow.addWidget(self.send_btn, 3)
        brow.addWidget(self.regen_btn)
        brow.addWidget(self.stop_btn)
        brow.addWidget(self.clear_btn)
        ll.addLayout(brow)
        split.addWidget(left)

        side = QWidget()
        sl = QVBoxLayout(side)
        mrow = QHBoxLayout()
        self.model = model_combo(self.cfg, "chat_model")
        refresh = QToolButton()
        refresh.setText("⟳")
        refresh.setToolTip("Refresh model list from NovelAI")
        refresh.clicked.connect(self.win.refresh_text_models)
        mrow.addWidget(self.model, 1)
        mrow.addWidget(refresh)
        sl.addWidget(labelled("Model"))
        sl.addLayout(mrow)
        sl.addWidget(labelled("System prompt"))
        self.system = QPlainTextEdit()
        self.system.setPlaceholderText("Optional: who the assistant should be, tone, rules…")
        self.system.setMaximumHeight(150)
        self.system.setPlainText(self.cfg.get("chat_system", ""))
        sl.addWidget(self.system)
        self.settings = TextSettings("Generation", "chat_settings", self.cfg, {
            "max_tokens": 1024, "temperature": 0.8, "top_p": 0.95, "top_k": 0, "min_p": 0.0,
            "frequency_penalty": 0.0, "presence_penalty": 0.0})
        sl.addWidget(self.settings)
        sl.addStretch(1)
        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setWidget(side)
        scroll.setFrameShape(QFrame.NoFrame)
        scroll.setMinimumWidth(300)
        split.addWidget(scroll)
        split.setStretchFactor(0, 1)
        split.setSizes([850, 330])

        QShortcut(QKeySequence("Ctrl+Return"), self, activated=self.send,
                  context=Qt.WidgetWithChildrenShortcut)
        self.render()
        self.update_buttons()

    def store_settings(self):
        self.cfg.set("chat_messages", self.messages[-200:])
        self.cfg.set("chat_system", self.system.toPlainText())
        self.cfg.set("chat_model", self.model.currentText())
        self.settings.store()

    def update_buttons(self):
        busy = bool(self.worker and self.worker.isRunning())
        self.send_btn.setEnabled(not busy)
        self.stop_btn.setEnabled(busy)
        self.regen_btn.setEnabled(not busy and bool(self.messages) and self.messages[-1]["role"] == "assistant")
        self.clear_btn.setEnabled(not busy)

    def render(self):
        pal = self.palette()
        mid = pal.color(QPalette.Mid).name()
        ai = self.win.ai_colour().name()
        parts = []
        if not self.messages:
            parts.append(f"<p style='color:{mid}'>Start a conversation below.</p>")
        for m in self.messages:
            who = "You" if m["role"] == "user" else "AI"
            colour = ai if m["role"] == "assistant" else pal.color(QPalette.Text).name()
            body = html.escape(m["content"]).replace("\n", "<br>") or "<i>…</i>"
            parts.append(f"<p><b style='color:{colour}'>{who}</b><br>{body}</p>")
        sb = self.view.verticalScrollBar()
        at_bottom = sb.value() >= sb.maximum() - 30
        self.view.setHtml("".join(parts))
        if at_bottom:
            sb.setValue(sb.maximum())

    def send(self):
        if self.worker and self.worker.isRunning():
            return
        text = self.input.toPlainText().strip()
        if not text:
            return
        if not self.win.require_token():
            return
        self.messages.append({"role": "user", "content": text})
        self.input.clear()
        self._start()

    def regenerate(self):
        if self.messages and self.messages[-1]["role"] == "assistant":
            self.messages.pop()
            self._start()

    def _start(self):
        token = self.win.require_token()
        if not token:
            return
        msgs = []
        if self.system.toPlainText().strip():
            msgs.append({"role": "system", "content": self.system.toPlainText().strip()})
        msgs += [{"role": m["role"], "content": m["content"]} for m in self.messages]
        body = {"model": self.model.currentText().strip(), "messages": msgs, "stream": True,
                **self.settings.values()}
        self.messages.append({"role": "assistant", "content": ""})
        self.render()
        self.store_settings()
        self.win.cfg.save()
        self.win.busy("chat", True)
        self.worker = StreamWorker(token, f"{TEXT_BASE}/oa/v1/chat/completions", body, chat=True)
        self.worker.chunk.connect(self.on_chunk)
        self.worker.status.connect(self.win.status)
        self.worker.failed.connect(lambda m: self.win.error("Chat failed", m))
        self.worker.finished.connect(self.on_finished)
        self.win.status("Waiting for reply…")
        self.worker.start()
        self.update_buttons()

    def on_chunk(self, text):
        self.messages[-1]["content"] += text
        if not self._render_timer.isActive():
            self._render_timer.start()

    def on_finished(self):
        if self.messages and self.messages[-1]["role"] == "assistant" and not self.messages[-1]["content"]:
            self.messages.pop()
        self.win.busy("chat", False)
        self.render()
        self.win.status("Ready.")
        self.update_buttons()
        self.store_settings()

    def stop(self):
        if self.worker:
            self.worker.cancelled = True

    def clear(self):
        self.messages.clear()
        self.render()
        self.update_buttons()


# ----------------------------------------------------------------------------
# Settings dialog
# ----------------------------------------------------------------------------

def stitch_images(images: list[QImage], vertical: bool, align: str, gap: int,
                  background: QColor | None, match: bool) -> QImage:
    """Joins images edge to edge. With match=False every source pixel is copied 1:1
    (no resampling); smaller images are aligned and the leftover space is filled with
    the background. With match=True larger images are scaled DOWN to the smallest
    width (vertical) / height (horizontal) so the edges line up."""
    imgs = []
    for im in images:
        im = im.convertToFormat(QImage.Format_ARGB32)
        imgs.append(im)
    if match and imgs:
        if vertical:
            target = min(i.width() for i in imgs)
            imgs = [i if i.width() == target else
                    i.scaledToWidth(target, Qt.SmoothTransformation) for i in imgs]
        else:
            target = min(i.height() for i in imgs)
            imgs = [i if i.height() == target else
                    i.scaledToHeight(target, Qt.SmoothTransformation) for i in imgs]
    if vertical:
        W = max(i.width() for i in imgs)
        H = sum(i.height() for i in imgs) + gap * (len(imgs) - 1)
    else:
        W = sum(i.width() for i in imgs) + gap * (len(imgs) - 1)
        H = max(i.height() for i in imgs)
    out = QImage(W, H, QImage.Format_ARGB32)
    if out.isNull():
        raise MemoryError("The stitched image is too large to create.")
    out.fill(background if background is not None else QColor(0, 0, 0, 0))
    p = QPainter(out)
    p.setCompositionMode(QPainter.CompositionMode_Source)   # exact copy, no blending
    pos = 0
    for im in imgs:
        if vertical:
            off = {"start": 0, "center": (W - im.width()) // 2, "end": W - im.width()}[align]
            p.drawImage(off, pos, im)
            pos += im.height() + gap
        else:
            off = {"start": 0, "center": (H - im.height()) // 2, "end": H - im.height()}[align]
            p.drawImage(pos, off, im)
            pos += im.width() + gap
    p.end()
    return out


def stitched_png(img: QImage, opaque: bool) -> bytes:
    """Lossless PNG; drops the alpha channel when the result is fully opaque."""
    if opaque:
        img = img.convertToFormat(QImage.Format_RGB888)
    buf = QBuffer()
    buf.open(QIODevice.WriteOnly)
    img.save(buf, "PNG")          # PNG is always lossless
    return bytes(buf.data())


class StitchTab(QWidget):
    MAX_DIM = 32767

    def __init__(self, win: "MainWindow"):
        super().__init__()
        self.win, self.cfg = win, win.cfg
        self.result: QImage | None = None
        self._bg_custom = QColor(self.cfg.get("stitch_bg_custom", "#000000"))
        self.setAcceptDrops(True)

        split = QSplitter(Qt.Horizontal, self)
        QHBoxLayout(self).addWidget(split)

        # ---- left: image list + options
        left = QWidget()
        ll = QVBoxLayout(left)
        ll.setContentsMargins(0, 0, 0, 0)
        ll.addWidget(labelled("Images to stitch"))
        self.list = QListWidget()
        self.list.setIconSize(QSize(56, 56))
        self.list.setDragDropMode(QListWidget.InternalMove)
        self.list.setDefaultDropAction(Qt.MoveAction)
        self.list.setSelectionMode(QListWidget.ExtendedSelection)
        self.list.model().rowsMoved.connect(lambda *_: self.schedule())
        self.list.setToolTip("Drag to reorder. Send images here from the Images tab "
                             "(right-click → Send to Stitch), add files, or drop files on this tab.")
        ll.addWidget(self.list, 1)
        self.empty_hint = QLabel("Right-click any image on the Images tab → “Send to Stitch”, "
                                 "or add files / drop them here.")
        self.empty_hint.setObjectName("dim")
        self.empty_hint.setWordWrap(True)
        ll.addWidget(self.empty_hint)
        r1 = QHBoxLayout()
        for text, slot in (("Add files…", self.add_files), ("▲", lambda: self.move(-1)),
                           ("▼", lambda: self.move(1)), ("Remove", self.remove_selected),
                           ("Clear", self.clear)):
            b = QPushButton(text)
            b.clicked.connect(slot)
            if text in ("▲", "▼"):
                b.setToolTip("Move selected up" if text == "▲" else "Move selected down")
                b.setFixedWidth(44)
            r1.addWidget(b)
        ll.addLayout(r1)

        opts = QGroupBox("Layout")
        of = QFormLayout(opts)
        self.direction = QComboBox()
        self.direction.addItem("Vertical  ↓  (stacked top to bottom)", True)
        self.direction.addItem("Horizontal  →  (side by side)", False)
        self.align = QComboBox()
        self.match = QCheckBox("Match sizes (scales larger images down)")
        self.match.setToolTip("Off = every pixel copied exactly (lossless); different-sized images "
                              "are aligned and padded.\nOn = larger images are shrunk so edges line up.")
        self.gap = QSpinBox()
        self.gap.setRange(0, 400)
        self.gap.setSuffix(" px")
        self.bg = QComboBox()
        for name, key in (("Transparent", "transparent"), ("Black", "black"), ("White", "white"),
                          ("Custom colour…", "custom")):
            self.bg.addItem(name, key)
        of.addRow("Direction", self.direction)
        of.addRow("Align", self.align)
        of.addRow("Gap", self.gap)
        of.addRow("Background", self.bg)
        of.addRow("", self.match)
        ll.addWidget(opts)
        split.addWidget(left)

        # ---- right: preview + export
        right = QWidget()
        rl = QVBoxLayout(right)
        rl.setContentsMargins(0, 0, 0, 0)
        self.view = ZoomView(STITCH_HINT)
        rl.addWidget(self.view, 1)
        self.info = QLabel("")
        self.info.setObjectName("dim")
        rl.addWidget(self.info)
        er = QHBoxLayout()
        fit = QPushButton("Fit")
        fit.clicked.connect(self.view.fit)
        one = QPushButton("100%")
        one.clicked.connect(self.view.actual_size)
        self.export_btn = QPushButton("Export PNG…")
        self.export_btn.setObjectName("generate")
        self.export_btn.clicked.connect(self.export)
        self.copy_btn = QPushButton("Copy")
        self.copy_btn.clicked.connect(self.copy)
        self.phone_btn = QToolButton()
        self.phone_btn.setText("Send to phone ▾")
        self.phone_btn.setPopupMode(QToolButton.InstantPopup)
        self.phone_menu = QMenu(self.phone_btn)
        self.phone_menu.aboutToShow.connect(lambda: (self.phone_menu.clear(), self.win.add_phone_menu(
            self.phone_menu, lambda: [share_temp_file(d, "stitched")] if (d := self.png_bytes()) else [])))
        self.phone_btn.setMenu(self.phone_menu)
        self.da_btn = QPushButton("Upload to DeviantArt…")
        self.da_btn.clicked.connect(self.upload_da)
        for w in (fit, one):
            er.addWidget(w)
        er.addStretch(1)
        er.addWidget(self.copy_btn)
        er.addWidget(self.phone_btn)
        er.addWidget(self.da_btn)
        er.addWidget(self.export_btn)
        rl.addLayout(er)
        split.addWidget(right)
        split.setStretchFactor(1, 1)
        split.setSizes([380, 850])

        self._timer = QTimer(self, singleShot=True, interval=120, timeout=self.rebuild)
        st = self.cfg.get("stitch", {})
        self.direction.setCurrentIndex(0 if st.get("vertical", True) else 1)
        self._fill_align()
        self.align.setCurrentIndex(max(0, self.align.findData(st.get("align", "center"))))
        self.gap.setValue(st.get("gap", 0))
        self.bg.setCurrentIndex(max(0, self.bg.findData(st.get("bg", "transparent"))))
        self.match.setChecked(st.get("match", False))
        self.direction.currentIndexChanged.connect(lambda _: (self._fill_align(), self.schedule()))
        for sig in (self.align.currentIndexChanged, self.gap.valueChanged, self.match.toggled):
            sig.connect(lambda *_: self.schedule())
        self.bg.activated.connect(self.on_bg)
        self.rebuild()

    def _fill_align(self):
        vertical = self.direction.currentData()
        cur = self.align.currentData() or "center"
        self.align.blockSignals(True)
        self.align.clear()
        names = (("Left", "start"), ("Centre", "center"), ("Right", "end")) if vertical else \
                (("Top", "start"), ("Middle", "center"), ("Bottom", "end"))
        for n, k in names:
            self.align.addItem(n, k)
        self.align.setCurrentIndex(max(0, self.align.findData(cur)))
        self.align.blockSignals(False)

    def store_settings(self):
        self.cfg.set("stitch", {"vertical": self.direction.currentData(), "align": self.align.currentData(),
                                "gap": self.gap.value(), "bg": self.bg.currentData(),
                                "match": self.match.isChecked()})
        self.cfg.set("stitch_bg_custom", self._bg_custom.name())

    # ---- items
    def add_image(self, data: bytes, name: str):
        img = QImage()
        if not img.loadFromData(data):
            self.win.flash(f"Skipped {name}: not an image.")
            return False
        it = QListWidgetItem(QIcon(QPixmap.fromImage(img.scaled(56, 56, Qt.KeepAspectRatio,
                                                                 Qt.SmoothTransformation))),
                             f"{name}\n{img.width()}×{img.height()}")
        it.setData(Qt.UserRole, data)
        self.list.addItem(it)
        self.schedule()
        return True

    def add_files(self):
        files, _ = QFileDialog.getOpenFileNames(self, "Add images", str(self.win.image_tab.output_dir()),
                                                "Images (*.png *.jpg *.jpeg *.webp *.bmp)")
        for fn in files:
            try:
                self.add_image(Path(fn).read_bytes(), Path(fn).name)
            except OSError as e:
                self.win.flash(f"Couldn't read {fn}: {e}")

    def dragEnterEvent(self, e):
        if e.mimeData().hasUrls():
            e.acceptProposedAction()

    def dropEvent(self, e):
        for url in e.mimeData().urls():
            if url.isLocalFile():
                try:
                    self.add_image(Path(url.toLocalFile()).read_bytes(), Path(url.toLocalFile()).name)
                except OSError:
                    pass

    def move(self, delta):
        rows = sorted({self.list.row(i) for i in self.list.selectedItems()})
        n = self.list.count()
        if not rows or (delta < 0 and rows[0] == 0) or (delta > 0 and rows[-1] == n - 1):
            return
        if delta > 0:
            rows.reverse()
        moved = []
        for r in rows:
            it = self.list.takeItem(r)
            self.list.insertItem(r + delta, it)
            moved.append(it)
        self.list.clearSelection()
        for it in moved:
            it.setSelected(True)
        self.schedule()

    def remove_selected(self):
        for it in self.list.selectedItems():
            self.list.takeItem(self.list.row(it))
        self.schedule()

    def clear(self):
        self.list.clear()
        self.schedule()

    def on_bg(self, _i):
        if self.bg.currentData() == "custom":
            c = QColorDialog.getColor(self._bg_custom, self, "Background colour")
            if c.isValid():
                self._bg_custom = c
        self.schedule()

    def background(self) -> QColor | None:
        key = self.bg.currentData()
        return {"transparent": None, "black": QColor(0, 0, 0), "white": QColor(255, 255, 255),
                "custom": self._bg_custom}[key]

    # ---- build
    def schedule(self):
        self._timer.start()

    def rebuild(self):
        n = self.list.count()
        self.empty_hint.setVisible(n == 0)
        for b in (self.export_btn, self.copy_btn, self.da_btn):
            b.setEnabled(n > 0)
        if n == 0:
            self.result = None
            self.view.clear_image()
            self.info.setText("")
            return
        imgs = []
        for i in range(n):
            im = QImage()
            im.loadFromData(self.list.item(i).data(Qt.UserRole))
            imgs.append(im)
        vertical = self.direction.currentData()
        gap = self.gap.value()
        if vertical:
            W, H = max(i.width() for i in imgs), sum(i.height() for i in imgs) + gap * (n - 1)
        else:
            W, H = sum(i.width() for i in imgs) + gap * (n - 1), max(i.height() for i in imgs)
        if not self.match.isChecked() and (W > self.MAX_DIM or H > self.MAX_DIM or W * H * 4 >= 2 ** 31):
            self.result = None
            self.view.clear_image()
            self.info.setText(f"Too big: {W}×{H} px. The limit is {self.MAX_DIM:,} px per side — "
                              "remove some images or split into two exports.")
            for b in (self.export_btn, self.copy_btn, self.da_btn):
                b.setEnabled(False)
            return
        try:
            self.result = stitch_images(imgs, vertical, self.align.currentData() or "center", gap,
                                        self.background(), self.match.isChecked())
        except MemoryError as e:
            self.result = None
            self.info.setText(str(e))
            return
        self.view.set_image(QPixmap.fromImage(self.result))
        self.view.fit()
        lossless = "pixels copied 1:1 (lossless)" if not self.match.isChecked() else \
            "larger images scaled down to match"
        self.info.setText(f"{self.result.width()}×{self.result.height()} px · {n} image"
                          f"{'s' if n != 1 else ''} · {lossless} · exports as PNG")
        self.store_settings()

    # ---- output
    def png_bytes(self) -> bytes | None:
        if self.result is None:
            return None
        return stitched_png(self.result, opaque=self.background() is not None)

    def export(self):
        data = self.png_bytes()
        if not data:
            return
        default = self.win.image_tab.output_dir() / f"stitched_{time.strftime('%Y%m%d-%H%M%S')}.png"
        fn, _ = QFileDialog.getSaveFileName(self, "Export stitched image", str(default), "PNG image (*.png)")
        if not fn:
            return
        if not fn.lower().endswith(".png"):
            fn += ".png"
        try:
            Path(fn).parent.mkdir(parents=True, exist_ok=True)
            Path(fn).write_bytes(data)
            self.win.flash(f"Exported {Path(fn).name} ({self.result.width()}×{self.result.height()}, "
                           f"{len(data) / 1e6:.1f} MB)")
        except OSError as e:
            self.win.error("Couldn't export", str(e))

    def copy(self):
        if self.result is not None:
            QGuiApplication.clipboard().setImage(self.result)
            self.win.flash("Stitched image copied to clipboard.")

    def upload_da(self):
        data = self.png_bytes()
        if data:
            DeviantArtUploadDialog(self.win, data, "stitched.png", suggested_tags="novelai, aiart").exec()


class OAuthCallbackWorker(QThread):
    """Listens on localhost for DeviantArt's redirect after you approve the app in your browser."""
    got = Signal(str)      # authorisation code
    failed = Signal(str)

    PAGE = ("<html><body style='background:#020904;color:#5dff8f;font-family:monospace;"
            "padding:40px;font-size:18px'><h2>{title}</h2><p>{msg}</p></body></html>")

    def __init__(self, port: int, state: str, timeout=300):
        super().__init__()
        self.port, self.state, self.timeout = port, state, timeout
        self.cancelled = False

    def run(self):
        import http.server
        import queue
        import socket
        import threading
        results: "queue.Queue[tuple[str, str]]" = queue.Queue()
        outer = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, *a):
                pass

            def do_GET(self):
                u = urllib.parse.urlparse(self.path)
                if u.path != "/callback":
                    self.send_response(404)
                    self.end_headers()
                    return
                q = urllib.parse.parse_qs(u.query)
                if q.get("state", [""])[0] != outer.state:
                    title, msg, res = "Link failed", "Security check failed (state mismatch). Try again.", ("err", "state mismatch")
                elif "error" in q:
                    desc = q.get("error_description", q["error"])[0]
                    title, msg, res = "Link cancelled", html.escape(desc), ("err", desc)
                else:
                    title, msg, res = ("DeviantArt linked", f"You can close this tab and go back to {APP_NAME}.",
                                       ("ok", q.get("code", [""])[0]))
                page = outer.PAGE.format(title=title, msg=msg).encode()
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(page)))
                self.end_headers()
                self.wfile.write(page)
                results.put(res)

        servers = []
        for family, host in ((socket.AF_INET, "127.0.0.1"), (socket.AF_INET6, "::1")):
            try:
                cls = type("S", (http.server.HTTPServer,), {"address_family": family})
                srv = cls((host, self.port), Handler)
                srv.timeout = 0.5
                servers.append(srv)
            except OSError:
                pass
        if not servers:
            self.failed.emit(f"Couldn't listen on port {self.port} — is something else using it? "
                             "Pick another port in Settings (and update your DeviantArt app's redirect URI).")
            return
        stop = threading.Event()

        def serve(srv):
            while not stop.is_set():
                srv.handle_request()
        threads = [threading.Thread(target=serve, args=(srv,), daemon=True) for srv in servers]
        for t in threads:
            t.start()
        deadline = time.time() + self.timeout
        try:
            while time.time() < deadline and not self.cancelled:
                try:
                    kind, val = results.get(timeout=0.25)
                except queue.Empty:
                    continue
                (self.got if kind == "ok" else self.failed).emit(val)
                return
            if not self.cancelled:
                self.failed.emit("Timed out waiting for DeviantArt. Try linking again.")
        finally:
            stop.set()
            for t in threads:
                t.join(1)
            for srv in servers:
                srv.server_close()


class DeviantArtLinker(QObject):
    """Runs the whole link flow: browser → approve → localhost callback → token exchange."""
    done = Signal(str)     # username
    failed = Signal(str)

    def __init__(self, account: DeviantArtAccount, parent=None):
        super().__init__(parent)
        self.account = account
        self._workers = []

    def start(self):
        d = self.account.data
        client_id = (d.get("client_id") or "").strip()
        if not client_id:
            self.failed.emit("Paste your DeviantArt app's client_id first.")
            return
        port = int(d.get("port", DA_DEFAULT_PORT))
        self.verifier, challenge = pkce_pair()
        self.state = b64url(os.urandom(16))
        self.listener = OAuthCallbackWorker(port, self.state)
        self.listener.got.connect(self._exchange)
        self.listener.failed.connect(self.failed)
        self.listener.start()
        QDesktopServices.openUrl(QUrl(da_authorize_url(client_id, port, challenge, self.state)))

    def cancel(self):
        if getattr(self, "listener", None):
            self.listener.cancelled = True

    def _exchange(self, code):
        d = self.account.data

        def work():
            tok = da_exchange_code(d["client_id"].strip(), d.get("client_secret", "").strip(), code,
                                   self.verifier, int(d.get("port", DA_DEFAULT_PORT)))
            name = ""
            try:
                name = da_whoami(tok["access_token"])
            except ApiError:
                pass
            return tok, name
        w = CallWorker(work)
        w.result.connect(self._stored)
        w.failed.connect(self.failed)
        self._workers.append(w)
        w.start()

    def _stored(self, res):
        tok, name = res
        self.account.store_tokens(tok)
        self.account.update(username=name)
        self.done.emit(name)


class DeviantArtUploadDialog(QDialog):
    def __init__(self, win: "MainWindow", png: bytes, filename: str, suggested_title="", suggested_tags=""):
        super().__init__(win)
        self.win, self.png, self.filename = win, png, filename
        self.account = DeviantArtAccount(win.cfg)
        self.setWindowTitle("Upload to DeviantArt")
        self.setMinimumWidth(680)
        lay = QVBoxLayout(self)
        top = QHBoxLayout()
        thumb = QLabel()
        pix = QPixmap()
        pix.loadFromData(png)
        thumb.setPixmap(pix.scaled(150, 150, Qt.KeepAspectRatio, Qt.SmoothTransformation))
        thumb.setFixedSize(156, 156)
        thumb.setAlignment(Qt.AlignCenter)
        top.addWidget(thumb)
        info = QVBoxLayout()
        self.acct = QLabel()
        self.acct.setWordWrap(True)
        info.addWidget(self.acct)
        mb = len(png) / 1e6
        size = QLabel(f"{pix.width()}×{pix.height()} px · "
                      + (f"{mb:.1f} MB" if mb >= 0.1 else f"{len(png) / 1e3:.0f} KB") + " PNG (lossless)")
        size.setObjectName("dim")
        info.addWidget(size)
        info.addStretch(1)
        top.addLayout(info, 1)
        lay.addLayout(top)

        form = QFormLayout()
        self.title = QLineEdit(suggested_title)
        self.title.setMaxLength(50)
        self.title.setPlaceholderText("Title (required, up to 50 characters)")
        self.desc = QPlainTextEdit()
        self.desc.setPlaceholderText("Description (optional)")
        self.desc.setMaximumHeight(90)
        self.tags = QLineEdit(suggested_tags)
        self.tags.setPlaceholderText("tags, separated, by commas (letters, numbers, underscores)")
        self.mode = QComboBox()
        self.mode.addItem("Publish to my gallery", True)
        self.mode.addItem("Save to Sta.sh only (private draft)", False)
        self.mature = QComboBox()
        self.mature.addItem("Not mature", None)
        self.mature.addItem("Mature — moderate", "moderate")
        self.mature.addItem("Mature — strict", "strict")
        self.classes = {}
        crow = QHBoxLayout()
        for c in ("nudity", "sexual", "gore", "language", "ideology"):
            cb = QCheckBox(c)
            self.classes[c] = cb
            crow.addWidget(cb)
        crow.addStretch(1)
        self.class_box = QWidget()
        self.class_box.setLayout(crow)
        self.ai = QCheckBox("Created with AI (always on)")
        self.ai.setToolTip("DeviantArt asks for AI-generated art to be labelled, so this is always sent.")
        self.ai.setChecked(True)
        self.ai.setEnabled(False)
        self.noai = QCheckBox("NoAI — don't allow third-party AI datasets to use this")
        self.noai.setChecked(win.cfg.get("da_noai", True))
        self.comments = QCheckBox("Allow comments")
        self.comments.setChecked(True)
        self.agree = QCheckBox("I agree to DeviantArt's Submission Policy and Terms of Service")
        form.addRow("Title", self.title)
        form.addRow("Description", self.desc)
        form.addRow("Tags", self.tags)
        form.addRow("Where", self.mode)
        form.addRow("Mature", self.mature)
        form.addRow("", self.class_box)
        for cb in (self.ai, self.noai, self.comments, self.agree):
            form.addRow("", cb)
        lay.addLayout(form)
        self.status = QLabel("")
        self.status.setWordWrap(True)
        self.status.setTextInteractionFlags(Qt.TextBrowserInteraction)
        self.status.setOpenExternalLinks(True)
        lay.addWidget(self.status)
        bb = QHBoxLayout()
        self.link_btn = QPushButton("Link account…")
        self.link_btn.clicked.connect(self.open_settings)
        bb.addWidget(self.link_btn)
        bb.addStretch(1)
        self.close_btn = QPushButton("Close")
        self.close_btn.clicked.connect(self.reject)
        self.go = QPushButton("Upload")
        self.go.setObjectName("generate")
        self.go.clicked.connect(self.upload)
        bb.addWidget(self.close_btn)
        bb.addWidget(self.go)
        lay.addLayout(bb)
        for sig in (self.title.textChanged, self.mode.currentIndexChanged, self.mature.currentIndexChanged,
                    self.agree.toggled):
            sig.connect(self.validate)
        self.tag_hint = QLabel("")
        self.tag_hint.setObjectName("dim")
        self.tag_hint.setWordWrap(True)
        lay.insertWidget(lay.indexOf(self.status), self.tag_hint)
        self.tag_completer = TagCompleter(win, self.tags, source=lambda frag: da_tag_search(self.account, frag),
                                          host=self, min_chars=3, on_error=self._tag_error)
        self.refresh_account()
        self.validate()
        self._w = None

    def _tag_error(self, msg):
        low = msg.lower()
        if "scope" in low or "insufficient" in low or "403" in low:
            if self.account.can_browse is None:
                # a link made before 1.9: now we know it lacks 'browse' (Settings will say so too)
                self.account.update(scope="basic user stash publish")
            self.tag_hint.setText("Tag suggestions need a fresh link: Settings → DeviantArt → Link account "
                                  "(one click — it adds the 'browse' permission).")

    def refresh_account(self):
        d = self.account.data
        if self.account.linked:
            name = d.get("username") or "your account"
            self.acct.setText(f"Uploading as <b>{html.escape(name)}</b> on DeviantArt.")
            self.link_btn.setText("Account…")
            if self.account.can_browse is False:
                self._tag_error("scope")
            else:
                self.tag_hint.setText("Type 3+ letters in Tags for DeviantArt's tag suggestions.")
        else:
            self.acct.setText("DeviantArt isn't linked yet. Click <b>Link account…</b> to set it up "
                              "(one-time, takes about two minutes).")
            self.tag_hint.setText("")
            self.link_btn.setText("Link account…")
        self.validate()

    def open_settings(self):
        self.win.open_settings(focus_deviantart=True)
        self.refresh_account()

    def validate(self, *_):
        publish = self.mode.currentData()
        self.class_box.setEnabled(self.mature.currentData() is not None)
        self.agree.setEnabled(publish)
        self.comments.setEnabled(publish)
        ok = (self.account.linked and bool(self.title.text().strip())
              and (not publish or self.agree.isChecked()))
        self.go.setEnabled(ok and not (self._w if hasattr(self, "_w") else None))
        self.go.setText("Publish" if publish else "Upload to Sta.sh")

    def upload(self):
        meta = {"title": self.title.text().strip(), "description": self.desc.toPlainText().strip(),
                "tags": clean_da_tags(self.tags.text()), "publish": self.mode.currentData(),
                "mature": self.mature.currentData(),
                "mature_classes": [k for k, cb in self.classes.items() if cb.isChecked()],
                "noai": self.noai.isChecked(), "allow_comments": self.comments.isChecked(),
                "agree": self.agree.isChecked()}
        self.win.cfg.set("da_noai", self.noai.isChecked())
        self.go.setEnabled(False)
        self.status.setText("Uploading…")
        self.win.busy("deviantart", True)
        self._w = CallWorker(da_upload, self.account, self.png, self.filename, meta)
        self._w.result.connect(self.on_done)
        self._w.failed.connect(self.on_fail)
        self._w.start()

    def on_done(self, res):
        self._w = None
        self.win.busy("deviantart", False)
        self.win.mascot("done", 6)
        url = html.escape(res["url"])
        what = "Published" if res["published"] else "Saved to Sta.sh"
        self.status.setText(f"✅ {what}: <a href='{url}'>{url}</a>")
        self.win.flash(f"{what} on DeviantArt.")
        self.go.setEnabled(False)
        self.close_btn.setText("Done")

    def on_fail(self, msg):
        self._w = None
        self.win.busy("deviantart", False)
        self.win.mascot("error", 8)
        self.status.setText(f"❌ {html.escape(msg)}")
        self.validate()


class SettingsDialog(QDialog):
    def __init__(self, win: "MainWindow", focus_deviantart=False, page=""):
        super().__init__(win)
        self.win = win
        self.setWindowTitle("Settings")
        self.setMinimumWidth(700)
        outer = QVBoxLayout(self)
        self.pages = QTabWidget()
        outer.addWidget(self.pages)
        general = QWidget()
        lay = QVBoxLayout(general)
        self.pages.addTab(general, "General")
        intro = QLabel(
            "Paste your <b>persistent API token</b> from NovelAI: open novelai.net → "
            "User Settings → Account → <i>Get Persistent API Token</i>. It starts with <code>pst-</code>.<br>"
            "It's stored only on this computer, in a file only you can read.")
        intro.setWordWrap(True)
        intro.setTextFormat(Qt.RichText)
        lay.addWidget(intro)
        form = QFormLayout()
        trow = QHBoxLayout()
        self.token = QLineEdit(win.cfg.get("token", ""))
        self.token.setEchoMode(QLineEdit.Password)
        self.token.setPlaceholderText("pst-…")
        show = QToolButton()
        show.setText("👁")
        show.setCheckable(True)
        show.toggled.connect(lambda on: self.token.setEchoMode(QLineEdit.Normal if on else QLineEdit.Password))
        test = QPushButton("Test")
        test.clicked.connect(self.test)
        trow.addWidget(self.token, 1)
        trow.addWidget(show)
        trow.addWidget(test)
        form.addRow("API token", trow)
        orow = QHBoxLayout()
        self.outdir = QLineEdit(str(win.image_tab.output_dir()))
        browse = QPushButton("Browse…")
        browse.clicked.connect(self.browse)
        orow.addWidget(self.outdir, 1)
        orow.addWidget(browse)
        form.addRow("Image folder", orow)
        self.autosave = QCheckBox("Automatically save every generated image")
        self.autosave.setChecked(win.cfg.get("autosave", True))
        form.addRow("", self.autosave)
        self.theme = QComboBox()
        for key, th in THEMES.items():
            self.theme.addItem(th["name"], key)
        self.theme.setCurrentIndex(max(0, self.theme.findData(T["key"])))
        form.addRow("Theme", self.theme)
        cfg = win.cfg
        self.scan = QCheckBox("CRT scanlines (retro themes)")
        self.scan.setChecked(cfg.get("scanlines", True))
        self.scan_img = QCheckBox("…including over the image viewer")
        self.scan_img.setChecked(cfg.get("scanlines_on_images", False))
        self.boot = QCheckBox("Boot-up screen on launch (retro themes)")
        self.boot.setChecked(cfg.get("boot_anim", True))
        self.static = QCheckBox("CRT static when switching images in a batch")
        self.static.setChecked(cfg.get("crt_static", True))
        self.tags = QCheckBox("Suggest tags while typing prompts")
        self.tags.setChecked(cfg.get("tag_suggest", True))
        for cb in (self.scan, self.scan_img, self.boot, self.static, self.tags):
            form.addRow("", cb)
        self.upd_dl = QCheckBox(f"On start, look in Downloads for a newer {BIN_NAME} file")
        self.upd_dl.setChecked(cfg.get("update_downloads", True))
        form.addRow("Updates", self.upd_dl)
        self.gh_repo = QLineEdit(cfg.get("github_repo", ""))
        self.gh_repo.setPlaceholderText(RELEASE_REPO)
        self.gh_repo.setToolTip("If set, the app checks that repo's latest GitHub Release for a "
                                f"'{BIN_NAME}' file on start and offers to install it.")
        form.addRow("GitHub releases", self.gh_repo)
        self.gh_token = QLineEdit(cfg.get("github_token", ""))
        self.gh_token.setEchoMode(QLineEdit.Password)
        self.gh_token.setPlaceholderText("not needed (the repo is public)")
        self.gh_token.setToolTip("GitHub → Settings → Developer settings → Fine-grained tokens → Generate.\n"
                                 "Repository access: only this repo. Permissions: Contents → Read-only.")
        form.addRow("GitHub token", self.gh_token)
        lay.addLayout(form)

        # DeviantArt
        self.da_account = DeviantArtAccount(cfg)
        self.da_box = QGroupBox("DeviantArt")
        dl = QVBoxLayout(self.da_box)
        steps = QLabel(
            "One-time setup: open <a href='https://www.deviantart.com/developers/apps'>deviantart.com/developers/apps</a>"
            " → <b>Register your application</b>. Choose client type <b>Public</b> (no secret needed) and add "
            "this exact <b>Redirect URI</b> to the whitelist, then paste the <b>client_id</b> below and "
            "click Link account.")
        steps.setWordWrap(True)
        steps.setTextFormat(Qt.RichText)
        steps.setOpenExternalLinks(True)
        dl.addWidget(steps)
        df = QFormLayout()
        rrow = QHBoxLayout()
        self.da_port = QSpinBox()
        self.da_port.setRange(1024, 65535)
        self.da_port.setValue(int(self.da_account.data.get("port", DA_DEFAULT_PORT)))
        self.da_redirect = QLineEdit(da_redirect_uri(self.da_port.value()))
        self.da_redirect.setReadOnly(True)
        copy = QToolButton()
        copy.setText("Copy")
        copy.clicked.connect(lambda: QGuiApplication.clipboard().setText(self.da_redirect.text()))
        self.da_port.valueChanged.connect(lambda v: self.da_redirect.setText(da_redirect_uri(v)))
        rrow.addWidget(self.da_redirect, 1)
        rrow.addWidget(copy)
        rrow.addWidget(QLabel("port"))
        rrow.addWidget(self.da_port)
        df.addRow("Redirect URI", rrow)
        self.da_client = QLineEdit(self.da_account.data.get("client_id", ""))
        self.da_client.setPlaceholderText("client_id from your DeviantArt app")
        df.addRow("client_id", self.da_client)
        self.da_secret = QLineEdit(self.da_account.data.get("client_secret", ""))
        self.da_secret.setEchoMode(QLineEdit.Password)
        self.da_secret.setPlaceholderText("leave empty for Public apps")
        df.addRow("client_secret", self.da_secret)
        dl.addLayout(df)
        lrow = QHBoxLayout()
        self.da_status = QLabel()
        self.da_status.setWordWrap(True)
        self.da_link = QPushButton("Link account")
        self.da_link.clicked.connect(self.link_da)
        self.da_unlink = QPushButton("Unlink")
        self.da_unlink.clicked.connect(self.unlink_da)
        lrow.addWidget(self.da_status, 1)
        lrow.addWidget(self.da_unlink)
        lrow.addWidget(self.da_link)
        dl.addLayout(lrow)
        da_page = QWidget()
        dpl = QVBoxLayout(da_page)
        dpl.addWidget(self.da_box)
        dpl.addStretch(1)
        self.pages.addTab(da_page, "DeviantArt")

        # Local engine (ComfyUI)
        local_page = QWidget()
        ll = QVBoxLayout(local_page)
        intro2 = QLabel(
            "Run your own Stable Diffusion checkpoints <b>with LoRAs from Civitai</b>, like PixAI, on your "
            "own GPU through <a href='https://github.com/comfyanonymous/ComfyUI'>ComfyUI</a>. Your local "
            "checkpoints then appear in the Images tab's Model list as <b>Local · …</b>. No Anlas used.<br>"
            "To use it from your phone, start ComfyUI with <code>--listen</code> and enter this "
            "computer's address (e.g. <code>http://192.168.1.20:8188</code>) in the Android app.")
        intro2.setWordWrap(True)
        intro2.setTextFormat(Qt.RichText)
        intro2.setOpenExternalLinks(True)
        ll.addWidget(intro2)
        lf = QFormLayout()
        self.comfy_on = QCheckBox("Use the local engine")
        self.comfy_on.setChecked(cfg.get("comfy_enabled", False))
        lf.addRow("", self.comfy_on)
        crow = QHBoxLayout()
        self.comfy_url = QLineEdit(cfg.get("comfy_url", COMFY_DEFAULT_URL))
        self.comfy_url.setPlaceholderText(COMFY_DEFAULT_URL)
        ctest = QPushButton("Test")
        ctest.clicked.connect(self.test_comfy)
        crow.addWidget(self.comfy_url, 1)
        crow.addWidget(ctest)
        lf.addRow("ComfyUI address", crow)
        lrow = QHBoxLayout()
        self.lora_dir = QLineEdit(cfg.get("comfy_lora_dir", ""))
        self.lora_dir.setPlaceholderText("e.g. ~/ComfyUI/models/loras")
        self.lora_dir.setToolTip("Where Civitai downloads go. Use ComfyUI's models/loras folder.")
        lbrowse = QPushButton("Browse…")
        lbrowse.clicked.connect(lambda: self.lora_dir.setText(
            QFileDialog.getExistingDirectory(self, "ComfyUI's LoRA folder", self.lora_dir.text() or str(Path.home()))
            or self.lora_dir.text()))
        lrow.addWidget(self.lora_dir, 1)
        lrow.addWidget(lbrowse)
        lf.addRow("LoRA folder", lrow)
        self.civ_token = QLineEdit(cfg.get("civitai_token", ""))
        self.civ_token.setEchoMode(QLineEdit.Password)
        self.civ_token.setPlaceholderText("optional — some downloads need it (civitai.com → Account → API Keys)")
        lf.addRow("Civitai API key", self.civ_token)
        ll.addLayout(lf)
        self.comfy_result = QLabel("")
        self.comfy_result.setWordWrap(True)
        ll.addWidget(self.comfy_result)
        ll.addStretch(1)
        self.pages.addTab(local_page, "Local engine")

        meshy_page = QWidget()
        ml = QVBoxLayout(meshy_page)
        mi = QLabel("<a href='https://www.meshy.ai'>Meshy</a> turns images and text into 3D models, and "
                    "retextures, rigs and animates them (the <b>3D</b> tab, F5). API access needs a Meshy "
                    "<b>Pro</b> plan or higher: meshy.ai → your avatar → <b>API</b> → Create API key. "
                    "Models are downloaded as soon as they're done, because Meshy deletes them after 3 days.")
        mi.setWordWrap(True)
        mi.setOpenExternalLinks(True)
        ml.addWidget(mi)
        mf = QFormLayout()
        self.meshy_key = QLineEdit(cfg.get("meshy_key", ""))
        self.meshy_key.setEchoMode(QLineEdit.Password)
        self.meshy_key.setPlaceholderText("msy_…")
        mf.addRow("Meshy API key", self.meshy_key)
        self.meshy_dir = QLineEdit(cfg.get("meshy_dir", ""))
        self.meshy_dir.setPlaceholderText(str(win.image_tab.output_dir() / "3D") if hasattr(win, "image_tab") else "")
        mrow = QHBoxLayout()
        mrow.addWidget(self.meshy_dir, 1)
        mb = QPushButton("Browse…")
        mb.clicked.connect(lambda: self.meshy_dir.setText(
            QFileDialog.getExistingDirectory(self, "Folder for 3D models", self.meshy_dir.text() or str(Path.home()))
            or self.meshy_dir.text()))
        mrow.addWidget(mb)
        mf.addRow("Model folder", mrow)
        mt = QPushButton("Check key")
        self.meshy_result = QLabel("")
        self.meshy_result.setWordWrap(True)

        def check_meshy():
            self.meshy_result.setText("Checking…")
            w = CallWorker(meshy_balance, self.meshy_key.text().strip())
            self._mw = w
            w.result.connect(lambda b: self.meshy_result.setText(
                f"✓ Key works — {int(b.get('balance', 0)):,} credits."))
            w.failed.connect(lambda m: self.meshy_result.setText(f"✗ {m}"))
            w.start()
        mt.clicked.connect(check_meshy)
        mf.addRow("", mt)
        ml.addLayout(mf)
        ml.addWidget(self.meshy_result)
        ml.addStretch(1)
        self.pages.addTab(meshy_page, "Meshy")
        if focus_deviantart:
            self.pages.setCurrentIndex(1)
        for i in range(self.pages.count()):
            if page and self.pages.tabText(i) == page:
                self.pages.setCurrentIndex(i)
        self._linker = None
        self.refresh_da()

        self.result = QLabel("")
        self.result.setWordWrap(True)
        lay.addWidget(self.result)
        lay.addStretch(1)
        bb = QDialogButtonBox(QDialogButtonBox.Save | QDialogButtonBox.Cancel)
        bb.accepted.connect(self.accept)
        bb.rejected.connect(self.reject)
        outer.addWidget(bb)
        self._w = None

    def _save_da_fields(self):
        self.da_account.update(client_id=self.da_client.text().strip(),
                               client_secret=self.da_secret.text().strip(),
                               port=self.da_port.value())

    def refresh_da(self):
        d = self.da_account.data
        if self.da_account.linked and self.da_account.can_browse is False:
            self.da_status.setText(f"⚠ Linked as <b>{html.escape(d.get('username') or 'your account')}</b> — "
                                   "click <b>Link account</b> again to turn on tag suggestions")
        elif self.da_account.linked:
            self.da_status.setText(f"✅ Linked as <b>{html.escape(d.get('username') or 'your account')}</b>")
        else:
            self.da_status.setText("Not linked.")
        self.da_unlink.setEnabled(self.da_account.linked)

    def link_da(self):
        self._save_da_fields()
        self.da_status.setText(f"Your browser should open — approve the app there, then come back to {APP_NAME}. "
                               "Waiting…")
        self.da_link.setEnabled(False)
        self._linker = DeviantArtLinker(self.da_account, self)
        self._linker.done.connect(lambda name: (self.refresh_da(), self.da_link.setEnabled(True)))
        self._linker.failed.connect(lambda m: (self.da_status.setText(f"❌ {html.escape(m)}"),
                                               self.da_link.setEnabled(True)))
        self._linker.start()

    def unlink_da(self):
        self.da_account.unlink()
        self.refresh_da()

    def reject(self):
        if self._linker:
            self._linker.cancel()
        super().reject()

    def browse(self):
        d = QFileDialog.getExistingDirectory(self, "Choose image folder", self.outdir.text())
        if d:
            self.outdir.setText(d)

    def test(self):
        tok = self.token.text().strip()
        if not tok:
            self.result.setText("Paste a token first.")
            return
        self.result.setText("Checking…")
        self._w = CallWorker(account_info, tok)
        self._w.result.connect(lambda info: self.result.setText(
            f"✅ Token works. Tier: {TIERS.get(info['tier'], info['tier'])}"
            f"{'' if info['active'] else ' (inactive)'} · Anlas: {info['anlas']:,}"))
        self._w.failed.connect(lambda m: self.result.setText(f"❌ {m}"))
        self._w.start()

    def test_comfy(self):
        self.comfy_result.setText("Connecting…")
        self._cw = CallWorker(comfy_models, self.comfy_url.text().strip() or COMFY_DEFAULT_URL)
        self._cw.result.connect(lambda r: self.comfy_result.setText(
            f"✅ Connected — {len(r['checkpoints'])} checkpoint(s), {len(r['loras'])} LoRA(s)."
            + ("" if r["checkpoints"] else " Put a checkpoint in ComfyUI's models/checkpoints folder.")))
        self._cw.failed.connect(lambda m: self.comfy_result.setText(f"❌ {html.escape(m)}"))
        self._cw.start()

    def accept(self):
        cfg = self.win.cfg
        local_before = (cfg.get("comfy_enabled"), cfg.get("comfy_url"))
        cfg.set("comfy_enabled", self.comfy_on.isChecked())
        cfg.set("comfy_url", self.comfy_url.text().strip() or COMFY_DEFAULT_URL)
        cfg.set("comfy_lora_dir", self.lora_dir.text().strip())
        cfg.set("civitai_token", self.civ_token.text().strip())
        meshy_before = cfg.get("meshy_key", "")
        cfg.set("meshy_key", self.meshy_key.text().strip())
        cfg.set("meshy_dir", self.meshy_dir.text().strip())
        if hasattr(self.win, "threed_tab"):
            QTimer.singleShot(0, self.win.threed_tab.reload_library)
            if cfg.get("meshy_key") != meshy_before:
                QTimer.singleShot(0, lambda: self.win.threed_tab.refresh_balance(quiet=True))
        if cfg.get("comfy_enabled") and (cfg.get("comfy_enabled"), cfg.get("comfy_url")) != local_before:
            QTimer.singleShot(0, lambda: self.win.image_tab.refresh_local(quiet=False))
        cfg.set("token", self.token.text().strip())
        cfg.set("output_dir", self.outdir.text().strip())
        cfg.set("autosave", self.autosave.isChecked())
        self._save_da_fields()
        if self._linker:
            self._linker.cancel()
        cfg.set("theme", self.theme.currentData())
        cfg.set("scanlines", self.scan.isChecked())
        cfg.set("scanlines_on_images", self.scan_img.isChecked())
        cfg.set("boot_anim", self.boot.isChecked())
        cfg.set("crt_static", self.static.isChecked())
        cfg.set("tag_suggest", self.tags.isChecked())
        cfg.set("update_downloads", self.upd_dl.isChecked())
        cfg.set("github_repo", self.gh_repo.text().strip())
        cfg.set("github_token", self.gh_token.text().strip())
        cfg.save()
        apply_theme(QApplication.instance(), self.theme.currentData())
        self.win.on_theme_changed()
        super().accept()


# ----------------------------------------------------------------------------
# Main window
# ----------------------------------------------------------------------------

class Updater(QObject):
    """Finds and installs new versions: from ~/Downloads, from a file you pick, or from a
    GitHub Releases page. Installing swaps the app file atomically, then restarts."""

    def __init__(self, win: "MainWindow"):
        super().__init__(win)
        self.win, self.cfg = win, win.cfg
        self._workers = []
        self.busy = False

    def _run(self, fn, *args, ok=None, err=None):
        w = CallWorker(fn, *args)
        if ok:
            w.result.connect(ok)
        w.failed.connect(err or (lambda m: None))
        w.finished.connect(lambda w=w: self._workers.remove(w) if w in self._workers else None)
        self._workers.append(w)
        w.start()
        return w

    # ---- after an update
    def whats_new(self, since: str | None):
        items = [(v, notes) for v, notes in CHANGELOG
                 if since is None or parse_version(v) > parse_version(since)]
        if not items:
            return
        body = "".join(f"<p><b>v{html.escape(v)}</b><br>" + "<br>".join(f"• {html.escape(n)}" for n in notes)
                       + "</p>" for v, notes in items[:6])
        head = (f"<h3>Updated to v{VERSION} ✓</h3>" if since else f"<h3>{APP_NAME} v{VERSION}</h3>")
        box = QMessageBox(self.win)
        box.setWindowTitle("What's new")
        box.setTextFormat(Qt.RichText)
        box.setText(head + body)
        box.setIconPixmap(goose_pixmap("done", 88, bg=T["bg"], dpr=self.win.devicePixelRatioF()))
        box.exec()

    def startup(self):
        if is_frozen():
            exe, legacy = current_exe(), legacy_installed_path()
            if legacy.exists() and legacy.resolve() == exe:
                # An old NovelAI Desktop updater just installed us into its folder.
                # Move to Gerät's own place, swap the menu entry, and restart from there.
                try:
                    target = install_binary(exe)
                    remove_legacy_install()     # safe: Linux keeps our running file alive
                except OSError as e:
                    return self.win.error("Couldn't finish moving to Gerät", str(e))
                self.win.flash("Moving into Gerät's new home — restarting…")
                QTimer.singleShot(400, lambda: restart_into(target))
                return
        last = self.cfg.get("last_version")
        self.cfg.set("last_version", VERSION)
        self.cfg.save()
        if last and parse_version(VERSION) > parse_version(last):
            self.win.flash(f"Updated to v{VERSION}.")
            self.whats_new(since=last)
        if not is_frozen():
            return
        exe, inst = current_exe(), installed_path()
        if not (inst.exists() and inst.resolve() == exe):
            self._offer_self_install(exe, inst)
            return
        if legacy_installed_path().parent.exists() or \
                (_data_home() / "applications" / f"{LEGACY_ID}.desktop").exists():
            remove_legacy_install()
        self.check(manual=False)

    # ---- running a copy that isn't the installed one (e.g. straight from Downloads)
    def _offer_self_install(self, exe: Path, inst: Path):
        def decide(inst_ver):
            if inst_ver and parse_version(inst_ver) >= parse_version(VERSION):
                if parse_version(inst_ver) > parse_version(VERSION):
                    self.win.flash(f"Heads-up: the installed copy is newer (v{inst_ver}) than this one (v{VERSION}).")
                return
            what = (f"replace v{inst_ver}" if inst_ver else
                    "replace NovelAI Desktop" if legacy_installed_path().exists() else "add it to your app menu")
            if self._ask("Install this version?",
                         f"You're running {APP_NAME} <b>v{VERSION}</b> from<br><code>{html.escape(str(exe))}</code>"
                         f"<br><br>Install it ({what})?", "Install && restart"):
                self._install_and_restart(exe)
        if inst.exists():
            self._run(probe_version, inst, ok=decide, err=lambda m: decide(None))
        else:
            decide(None)

    # ---- checking
    def check(self, manual=False):
        if self.busy:
            return
        if not is_frozen():
            if manual:
                QMessageBox.information(self.win, "Updates",
                                        f"Updates work in the packaged app ({BIN_NAME}). You're running the "
                                        "Python source — just replace novelai_desktop.py.")
            return
        self.busy = True
        repo = (self.cfg.get("github_repo") or "").strip()
        if not repo or repo.lower() == OLD_RELEASE_REPO.lower():
            repo = RELEASE_REPO         # the repo moved; it's public now, so no token is needed
            self.cfg.set("github_repo", repo)
        gh_token = (self.cfg.get("github_token") or "").strip()
        use_downloads = self.cfg.get("update_downloads", True) or manual

        def work():
            found = find_download_updates(self.cfg) if use_downloads else []
            gh, gh_err = None, None
            if repo:
                try:
                    gh = github_latest(repo, gh_token)
                except ApiError as e:
                    gh_err = str(e)
            return found, gh, gh_err

        def done(res):
            self.cfg.save()
            try:
                self._after_check(res, manual, repo)
            finally:
                if not getattr(self, "_downloading", False):
                    self.busy = False

        def fail(msg):
            self.busy = False
            if manual:
                self.win.error("Update check failed", msg)
        self._run(work, ok=done, err=fail)

    def _after_check(self, res, manual, repo):
        if True:
            found, gh, gh_err = res
            ignored = set(self.cfg.get("ignored_updates", []))
            found = [f for f in found if manual or f[1] not in ignored]
            gh_newer = gh if gh and parse_version(gh["version"]) > parse_version(VERSION) else None
            best_dl = found[0] if found else None
            if gh_newer and (not best_dl or parse_version(gh_newer["version"]) >= parse_version(best_dl[0])):
                return self._offer_github(gh_newer)
            if best_dl:
                return self._offer_download(*best_dl)
            if manual:
                extra = f"<br><br>GitHub check: {html.escape(gh_err)}" if gh_err else ""
                where = f"your Downloads folder ({html.escape(str(downloads_dir()))})"
                if repo:
                    where += f" and github.com/{html.escape(repo)}"
                QMessageBox.information(self.win, "Updates",
                                        f"You're up to date — <b>v{VERSION}</b>.<br><br>Looked in {where}.{extra}")

    def _ask(self, title, html_text, yes_label, ignore=False):
        box = QMessageBox(self.win)
        box.setWindowTitle(title)
        box.setTextFormat(Qt.RichText)
        box.setText(html_text)
        yes = box.addButton(yes_label.replace("&&", "&&"), QMessageBox.AcceptRole)
        box.addButton("Not now", QMessageBox.RejectRole)
        ign = box.addButton("Ignore this file", QMessageBox.DestructiveRole) if ignore else None
        box.setDefaultButton(yes)
        box.exec()
        clicked = box.clickedButton()
        if ign is not None and clicked is ign:
            return "ignore"
        return clicked is yes

    def _offer_download(self, ver, path):
        ans = self._ask("Update found",
                        f"<b>{APP_NAME} v{html.escape(ver)}</b> is in your Downloads:<br>"
                        f"<code>{html.escape(path)}</code><br><br>You have v{VERSION}. Install it and restart?",
                        "Install && restart", ignore=True)
        if ans == "ignore":
            self.cfg.set("ignored_updates", list(set(self.cfg.get("ignored_updates", [])) | {path}))
            self.cfg.save()
        elif ans:
            self._install_and_restart(Path(path))

    def _offer_github(self, rel):
        notes = html.escape(rel["notes"][:600]).replace("\n", "<br>")
        if not self._ask("Update available",
                         f"<b>{APP_NAME} v{html.escape(rel['version'])}</b> is available "
                         f"(you have v{VERSION}).<br><br>{notes}", "Download, install && restart"):
            return
        self._downloading = True
        self.win.busy("update", True)
        dlg = QProgressDialog("Downloading update…", "Cancel", 0, 100, self.win)
        dlg.setWindowTitle("Updating")
        dlg.setMinimumDuration(0)
        dlg.setValue(0)
        dest = installed_path().with_name(BIN_NAME + ".download")
        bridge = ProgressBridge()
        bridge.progress.connect(lambda d, t: dlg.setValue(int(d * 100 / t)) if t else dlg.setLabelText(
            f"Downloading update… {d / 1e6:.0f} MB"))

        token = (self.cfg.get("github_token") or "").strip()

        def work():
            sha = None
            if rel.get("sha256_url"):
                sha = fetch_text(rel["sha256_url"], token).split()[0]
            download_file(rel["url"], dest, lambda d, t: bridge.progress.emit(d, t), sha, token)
            ver = probe_version(dest)
            if not ver or parse_version(ver) <= parse_version(VERSION):
                raise ApiError(f"The downloaded file reports version {ver or 'unknown'} — not installing it.")
            return dest

        def ok(path):
            dlg.close()
            self.win.busy("update", False)
            self._downloading = False
            self.busy = False
            self._install_and_restart(path, cleanup=True)

        def fail(m):
            dlg.close()
            self.win.busy("update", False)
            self._downloading = False
            self.busy = False
            self.win.error("Update failed", m)
        self._run(work, ok=ok, err=fail)

    def install_from_file(self):
        if not is_frozen():
            return self.check(manual=True)
        fn, _ = QFileDialog.getOpenFileName(self.win, f"Choose a {BIN_NAME} file", str(downloads_dir()))
        if not fn:
            return
        self.win.status("Checking that file…")

        def ok(ver):
            self.win.status("Ready.")
            if not ver:
                return self.win.error("Not an update", f"That file isn't a {APP_NAME} app.")
            older = parse_version(ver) < parse_version(VERSION)
            msg = (f"That file is <b>v{html.escape(ver)}</b>; you have v{VERSION}."
                   + ("<br><br><b>It's older</b> — install it anyway (downgrade)?" if older else "<br><br>Install it and restart?"))
            if self._ask("Install update", msg, "Install && restart"):
                self._install_and_restart(Path(fn))
        self._run(probe_version, Path(fn), ok=ok, err=lambda m: self.win.error("Update failed", m))

    def _install_and_restart(self, src: Path, cleanup=False):
        try:
            # save everything first: the new version starts with your settings and prompts
            for tab in (self.win.image_tab, self.win.story_tab, self.win.chat_tab, self.win.stitch_tab):
                tab.store_settings()
            self.cfg.save()
            target = install_binary(src)
            if cleanup and src != target:
                src.unlink(missing_ok=True)
            remove_legacy_install()
        except OSError as e:
            return self.win.error("Couldn't install the update", str(e))
        self.win.flash("Installed — restarting…")
        QTimer.singleShot(300, lambda: restart_into(target))


class ProgressBridge(QObject):
    progress = Signal(object, object)


class BootScreen(QWidget):
    """A short, skippable power-on sequence for the retro themes."""
    LINES = [
        "GERÄT  ROM BIOS  v{ver}",
        "(C) 1987 GOOSEWORKS TERMINAL SYSTEMS",
        "",
        "MEMORY TEST .............. 640K OK",
        "PHOSPHOR WARM-UP ......... OK",
        "LINK  IMAGE.NOVELAI.NET .. READY",
        "LINK  TEXT.NOVELAI.NET ... READY",
        "LOADING GOOSE.SYS ........ OK",
        "NOVELAI CLIENT ........... ONLINE",
        "",
        "READY.",
    ]

    def __init__(self, win, on_done):
        super().__init__(win)
        self.on_done = on_done
        self.lines = [l.format(ver=VERSION) for l in self.LINES]
        self.total = sum(len(l) for l in self.lines)
        self.chars = 0
        self.fade = 1.0
        self.setGeometry(win.rect())
        self.setFocusPolicy(Qt.StrongFocus)
        self.timer = QTimer(self, interval=12, timeout=self.tick)
        self.timer.start()
        self.show()
        self.raise_()
        win.scanlines.raise_()
        self.setFocus()

    def tick(self):
        if self.chars < self.total:
            self.chars += 6
        else:
            self.fade -= 0.08
            if self.fade <= 0:
                return self.finish()
        self.update()

    def finish(self):
        self.timer.stop()
        self.hide()
        self.deleteLater()
        self.on_done()

    def mousePressEvent(self, _e):
        self.finish()

    def keyPressEvent(self, _e):
        self.finish()

    def paintEvent(self, _e):
        p = QPainter(self)
        p.setOpacity(max(0.0, self.fade))
        p.fillRect(self.rect(), qc("bg"))
        f = QFont(RETRO_DISPLAY)
        f.setPixelSize(26)
        p.setFont(f)
        p.setPen(qc("text"))
        if not hasattr(self, "_logo"):
            dpr = self.devicePixelRatioF()
            self._logo = svg_pixmap(unit_svg(), 120, dpr)
            self._goose = goose_pixmap("idle", 150, bg=T["bg"], dpr=dpr)
        p.drawPixmap(self.width() - 40 - 120, 40, self._logo)
        if self.chars >= self.total:
            p.drawPixmap(self.width() - 40 - 150, self.height() - 40 - 150, self._goose)
        x, y, lh = 40, 60, 30
        left = self.chars
        for line in self.lines:
            shown = line[:max(0, left)]
            p.drawText(x, y, shown)
            left -= len(line)
            if left < 0:
                p.fillRect(x + p.fontMetrics().horizontalAdvance(shown) + 2, y - 20, 12, 24, qc("text"))
                break
            y += lh
        p.end()


# ----------------------------------------------------------------------------
# 3D: a small glTF/GLB loader and OpenGL viewer (textures, skins, animations)
# ----------------------------------------------------------------------------

from array import array as _array

_GLTF_COMP = {5120: ("b", 1), 5121: ("B", 1), 5122: ("h", 2), 5123: ("H", 2), 5125: ("I", 4), 5126: ("f", 4)}
_GLTF_NCOMP = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT2": 4, "MAT3": 9, "MAT4": 16}
_GLTF_NORM = {"b": 127.0, "B": 255.0, "h": 32767.0, "H": 65535.0}


class GltfError(ApiError):
    pass


def parse_glb(data: bytes) -> tuple[dict, bytes]:
    """Splits a .glb into its JSON and binary chunk (also accepts plain .gltf with embedded buffers)."""
    if data[:4] == b"glTF":
        import struct
        length = struct.unpack_from("<I", data, 8)[0]
        off, js, binbuf = 12, None, b""
        while off < min(length, len(data)):
            clen, ctype = struct.unpack_from("<II", data, off)
            chunk = data[off + 8: off + 8 + clen]
            if ctype == 0x4E4F534A:
                js = json.loads(chunk.decode("utf-8"))
            elif ctype == 0x004E4942:
                binbuf = chunk
            off += 8 + clen
        if js is None:
            raise GltfError("That file isn't a valid GLB.")
        return js, binbuf
    try:
        js = json.loads(data.decode("utf-8"))
    except (UnicodeDecodeError, ValueError):
        raise GltfError("That file isn't a glTF/GLB model.") from None
    uri = (js.get("buffers") or [{}])[0].get("uri", "")
    binbuf = base64.b64decode(uri.split(",", 1)[1]) if uri.startswith("data:") else b""
    return js, binbuf


def gltf_accessor(g: dict, binbuf: bytes, idx: int, as_float=False):
    """Returns (flat array, components per element)."""
    a = g["accessors"][idx]
    fmt, size = _GLTF_COMP[a["componentType"]]
    n = _GLTF_NCOMP[a["type"]]
    count = a["count"]
    out = _array(fmt)
    if "bufferView" in a:
        bv = g["bufferViews"][a["bufferView"]]
        off = bv.get("byteOffset", 0) + a.get("byteOffset", 0)
        stride = bv.get("byteStride", 0) or size * n
        if stride == size * n:
            out.frombytes(binbuf[off: off + count * stride])
        else:
            for k in range(count):
                s = off + k * stride
                out.frombytes(binbuf[s: s + size * n])
    else:
        out.extend([0] * (count * n))
    if as_float and fmt != "f":
        scale = _GLTF_NORM.get(fmt, 1.0) if a.get("normalized") else 1.0
        out = _array("f", (v / scale for v in out))
    return out, n


def _qmat(m16) -> QMatrix4x4:
    """glTF matrices are column-major; QMatrix4x4's constructor wants rows."""
    m = list(m16)
    return QMatrix4x4(m[0], m[4], m[8], m[12], m[1], m[5], m[9], m[13],
                      m[2], m[6], m[10], m[14], m[3], m[7], m[11], m[15])


class GltfScene:
    """Everything the viewer needs from a glTF file, in plain Python (no numpy)."""

    def __init__(self, data: bytes):
        g, binbuf = parse_glb(data)
        self.g = g
        self.nodes = g.get("nodes", [])
        self.parents = {}
        for i, n in enumerate(self.nodes):
            for c in n.get("children", []):
                self.parents[c] = i
        self.rest = [self._trs(n) for n in self.nodes]
        self.images = []
        for img in g.get("images", []):
            raw = b""
            if "bufferView" in img:
                bv = g["bufferViews"][img["bufferView"]]
                raw = binbuf[bv.get("byteOffset", 0): bv.get("byteOffset", 0) + bv["byteLength"]]
            elif img.get("uri", "").startswith("data:"):
                raw = base64.b64decode(img["uri"].split(",", 1)[1])
            self.images.append(raw)
        self.textures = [t.get("source") for t in g.get("textures", [])]
        self.prims = []        # dicts: node, skin, pos, nrm, uv, joints, weights, idx, color, image
        lo, hi = [1e30] * 3, [-1e30] * 3
        for ni, node in enumerate(self.nodes):
            if "mesh" not in node:
                continue
            mesh = g["meshes"][node["mesh"]]
            for p in mesh.get("primitives", []):
                if p.get("mode", 4) != 4 or "POSITION" not in p.get("attributes", {}):
                    continue
                at = p["attributes"]
                pos, _ = gltf_accessor(g, binbuf, at["POSITION"], True)
                acc = g["accessors"][at["POSITION"]]
                prim = {"node": ni, "skin": node.get("skin"), "pos": pos, "count": len(pos) // 3}
                prim["nrm"] = gltf_accessor(g, binbuf, at["NORMAL"], True)[0] if "NORMAL" in at else None
                prim["uv"] = gltf_accessor(g, binbuf, at["TEXCOORD_0"], True)[0] if "TEXCOORD_0" in at else None
                if node.get("skin") is not None and "JOINTS_0" in at and "WEIGHTS_0" in at:
                    j, _ = gltf_accessor(g, binbuf, at["JOINTS_0"])
                    prim["joints"] = _array("f", j)
                    prim["weights"] = gltf_accessor(g, binbuf, at["WEIGHTS_0"], True)[0]
                else:
                    prim["skin"] = None
                if "indices" in p:
                    idx, _ = gltf_accessor(g, binbuf, p["indices"])
                    prim["idx"] = _array("I", idx)
                else:
                    prim["idx"] = _array("I", range(prim["count"]))
                mat = g.get("materials", [])[p["material"]] if "material" in p else {}
                pbr = mat.get("pbrMetallicRoughness", {})
                prim["color"] = pbr.get("baseColorFactor", [1, 1, 1, 1])
                tex = pbr.get("baseColorTexture", {}).get("index")
                prim["image"] = self.textures[tex] if tex is not None and tex < len(self.textures) else None
                if prim["nrm"] is None:
                    prim["nrm"] = self._normals(pos, prim["idx"])
                if prim["uv"] is None:
                    prim["uv"] = _array("f", [0.0] * (prim["count"] * 2))
                self.prims.append(prim)
                # bounds in world space (rest pose), from the accessor's min/max corners
                w = self.world_rest(ni) if prim["skin"] is None else QMatrix4x4()
                mn, mx = acc.get("min"), acc.get("max")
                if not mn or not mx:
                    mn = [min(pos[k::3]) for k in range(3)]
                    mx = [max(pos[k::3]) for k in range(3)]
                for cx in (mn[0], mx[0]):
                    for cy in (mn[1], mx[1]):
                        for cz in (mn[2], mx[2]):
                            v = w.map(QVector3D(cx, cy, cz))
                            for k, c in enumerate((v.x(), v.y(), v.z())):
                                lo[k], hi[k] = min(lo[k], c), max(hi[k], c)
        if not self.prims:
            raise GltfError("The model has no triangles to show.")
        self.bounds = (lo, hi)
        self.skins = []
        for s in g.get("skins", []):
            ibm = []
            if "inverseBindMatrices" in s:
                m, _ = gltf_accessor(g, binbuf, s["inverseBindMatrices"], True)
                ibm = [_qmat(m[k * 16:(k + 1) * 16]) for k in range(len(s["joints"]))]
            else:
                ibm = [QMatrix4x4() for _ in s["joints"]]
            self.skins.append({"joints": s["joints"], "ibm": ibm})
        self.animations = []
        for ai, an in enumerate(g.get("animations", [])):
            samplers = []
            for sm in an.get("samplers", []):
                t, _ = gltf_accessor(g, binbuf, sm["input"], True)
                v, n = gltf_accessor(g, binbuf, sm["output"], True)
                samplers.append({"t": t, "v": v, "n": n, "interp": sm.get("interpolation", "LINEAR")})
            chans = []
            for ch in an.get("channels", []):
                tgt = ch.get("target", {})
                if "node" in tgt and tgt.get("path") in ("translation", "rotation", "scale"):
                    chans.append((tgt["node"], tgt["path"], samplers[ch["sampler"]]))
            length = max((s["t"][-1] for s in samplers if len(s["t"])), default=0.0)
            if chans and length > 0:
                self.animations.append({"name": an.get("name") or f"Clip {ai + 1}", "chans": chans, "length": length})

    @staticmethod
    def _trs(n):
        if "matrix" in n:
            return ("m", _qmat(n["matrix"]))
        t = n.get("translation", [0, 0, 0])
        r = n.get("rotation", [0, 0, 0, 1])
        s = n.get("scale", [1, 1, 1])
        return ("trs", QVector3D(*t), QQuaternion(r[3], r[0], r[1], r[2]), QVector3D(*s))

    @staticmethod
    def _compose(trs) -> QMatrix4x4:
        if trs[0] == "m":
            return QMatrix4x4(trs[1])
        m = QMatrix4x4()
        m.translate(trs[1])
        m.rotate(trs[2])
        m.scale(trs[3])
        return m

    def world_rest(self, ni) -> QMatrix4x4:
        m = self._compose(self.rest[ni])
        p = self.parents.get(ni)
        while p is not None:
            m = self._compose(self.rest[p]) * m
            p = self.parents.get(p)
        return m

    @staticmethod
    def _normals(pos, idx):
        nrm = [0.0] * len(pos)
        for k in range(0, len(idx) - 2, 3):
            a, b, c = idx[k] * 3, idx[k + 1] * 3, idx[k + 2] * 3
            ux, uy, uz = pos[b] - pos[a], pos[b + 1] - pos[a + 1], pos[b + 2] - pos[a + 2]
            vx, vy, vz = pos[c] - pos[a], pos[c + 1] - pos[a + 1], pos[c + 2] - pos[a + 2]
            nx, ny, nz = uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx
            for v in (a, b, c):
                nrm[v] += nx; nrm[v + 1] += ny; nrm[v + 2] += nz
        return _array("f", nrm)

    @staticmethod
    def _sample(s, t):
        times, vals, n = s["t"], s["v"], s["n"]
        cubic = s["interp"] == "CUBICSPLINE"
        stride = n * 3 if cubic else n
        mid = n if cubic else 0

        def val(i):
            return vals[i * stride + mid: i * stride + mid + n]
        if t <= times[0]:
            return val(0), None, 0.0
        if t >= times[-1]:
            return val(len(times) - 1), None, 0.0
        import bisect
        i = bisect.bisect_right(times, t) - 1
        if s["interp"] == "STEP":
            return val(i), None, 0.0
        f = (t - times[i]) / max(times[i + 1] - times[i], 1e-9)
        return val(i), val(i + 1), f

    def pose(self, anim: dict | None, t: float) -> list:
        """World matrices for every node at time t of the animation (rest pose if None)."""
        local = list(self.rest)
        if anim:
            over: dict[int, list] = {}
            for node, path, s in anim["chans"]:
                a, b, f = self._sample(s, t)
                cur = over.setdefault(node, list(local[node]) if local[node][0] == "trs"
                                      else ["trs", QVector3D(), QQuaternion(), QVector3D(1, 1, 1)])
                if path == "rotation":
                    qa = QQuaternion(a[3], a[0], a[1], a[2])
                    q = QQuaternion.slerp(qa, QQuaternion(b[3], b[0], b[1], b[2]), f) if b else qa
                    cur[2] = q.normalized()
                else:
                    v = [a[k] + (b[k] - a[k]) * f for k in range(3)] if b else list(a[:3])
                    cur[1 if path == "translation" else 3] = QVector3D(*v)
            for node, cur in over.items():
                local[node] = tuple(cur)
        world: list = [None] * len(self.nodes)

        def w(i):
            if world[i] is None:
                p = self.parents.get(i)
                world[i] = (w(p) * self._compose(local[i])) if p is not None else self._compose(local[i])
            return world[i]
        for i in range(len(self.nodes)):
            w(i)
        return world


_VERT = """#version 330 core
layout(location=0) in vec3 a_pos;
layout(location=1) in vec3 a_nrm;
layout(location=2) in vec2 a_uv;
layout(location=3) in vec4 a_joints;
layout(location=4) in vec4 a_weights;
uniform mat4 u_vp;
uniform mat4 u_model;
uniform bool u_skinned;
uniform mat4 u_joints[MAXJ];
out vec3 v_nrm;
out vec2 v_uv;
void main() {
    mat4 m = u_model;
    if (u_skinned) {
        m = a_weights.x * u_joints[int(a_joints.x)] + a_weights.y * u_joints[int(a_joints.y)]
          + a_weights.z * u_joints[int(a_joints.z)] + a_weights.w * u_joints[int(a_joints.w)];
    }
    vec4 wp = m * vec4(a_pos, 1.0);
    v_nrm = mat3(m) * a_nrm;
    v_uv = a_uv;
    gl_Position = u_vp * wp;
}
"""
_FRAG = """#version 330 core
in vec3 v_nrm;
in vec2 v_uv;
uniform sampler2D u_tex;
uniform bool u_has_tex;
uniform vec4 u_color;
uniform vec3 u_light;
uniform vec3 u_view;
out vec4 frag;
void main() {
    vec3 n = normalize(v_nrm);
    if (!gl_FrontFacing) n = -n;
    vec4 base = u_color * (u_has_tex ? texture(u_tex, v_uv) : vec4(1.0));
    if (base.a < 0.05) discard;
    float d = max(dot(n, normalize(u_light)), 0.0);
    float fill = max(dot(n, normalize(vec3(-0.6, 0.3, -0.7))), 0.0);
    float rim = pow(1.0 - max(dot(n, normalize(u_view)), 0.0), 3.0);
    vec3 c = base.rgb * (0.38 + 0.72 * d + 0.18 * fill) + vec3(0.12) * rim;
    frag = vec4(c, base.a);
}
"""


class ModelView(QOpenGLWidget):
    """Spin (drag), zoom (wheel), pan (right-drag or Shift-drag) a glTF model; plays its animations."""
    clips_changed = Signal(list)

    def __init__(self, parent=None):
        super().__init__(parent)
        fmt = QSurfaceFormat()
        fmt.setVersion(3, 3)
        fmt.setProfile(QSurfaceFormat.CoreProfile)
        fmt.setDepthBufferSize(24)
        fmt.setSamples(4)
        self.setFormat(fmt)
        self.setMinimumSize(240, 200)
        self.scene: GltfScene | None = None
        self._pending: GltfScene | None = None
        self._gpu: list = []
        self._textures: dict = {}
        self.prog = None
        self.yaw, self.pitch, self.dist = 35.0, 15.0, 3.0
        self.target = QVector3D(0, 0, 0)
        self.radius = 1.0
        self.anim_index = -1
        self.playing = True
        self.t0 = time.monotonic()
        self.t_paused = 0.0
        self._drag = None
        self.message = "No model yet."
        self.failed = False
        self._timer = QTimer(self, interval=33, timeout=self._tick)

    # ---- public
    def set_model(self, data: bytes | None):
        if not data:
            self.scene = None
            self._pending = None
            self.message = "No model yet."
            self.clips_changed.emit([])
            self.update()
            return
        try:
            scene = GltfScene(data)
        except Exception as e:  # noqa: BLE001
            self.scene = None
            self.message = f"Couldn't show this model: {e}"
            self.clips_changed.emit([])
            self.update()
            return
        self._pending = scene
        lo, hi = scene.bounds
        self.target = QVector3D(*[(lo[k] + hi[k]) / 2 for k in range(3)])
        self.radius = max(1e-3, math.sqrt(sum((hi[k] - lo[k]) ** 2 for k in range(3))) / 2)
        self.dist = self.radius * 3.6
        self.yaw, self.pitch = 35.0, 12.0
        self.anim_index = 0 if scene.animations else -1
        self.t0 = time.monotonic()
        self.clips_changed.emit([a["name"] for a in scene.animations])
        self._timer.start() if scene.animations else self._timer.stop()
        self.update()

    def set_clip(self, i: int):
        self.anim_index = i
        self.t0 = time.monotonic()
        self.update()

    def set_playing(self, on: bool):
        if on and not self.playing:
            self.t0 = time.monotonic() - self.t_paused
        elif not on and self.playing:
            self.t_paused = time.monotonic() - self.t0
        self.playing = on
        self.update()

    def reset_view(self):
        if self.scene:
            self.yaw, self.pitch, self.dist = 35.0, 12.0, self.radius * 3.6
            self.update()

    # ---- GL
    def initializeGL(self):
        f = self.context().functions()
        f.glEnable(0x0B71)    # DEPTH_TEST
        self.failed = False
        self.context().aboutToBeDestroyed.connect(self._cleanup)
        if self.scene is not None and self._pending is None:
            self._pending = self.scene      # new context (e.g. the widget was re-parented): upload again

    def _cleanup(self):
        self.makeCurrent()
        self._release()
        self.prog = None
        self.doneCurrent()

    def _upload(self, scene: GltfScene):
        self._release()
        maxj = max([len(s["joints"]) for s in scene.skins] + [1])
        prog = QOpenGLShaderProgram(self)
        ok = prog.addShaderFromSourceCode(QOpenGLShader.Vertex, _VERT.replace("MAXJ", str(maxj)))
        ok = ok and prog.addShaderFromSourceCode(QOpenGLShader.Fragment, _FRAG)
        ok = ok and prog.link()
        if not ok:
            self.failed = True
            self.message = "This computer's graphics driver couldn't run the 3D viewer."
            return
        self.prog = prog
        prog.bind()
        for p in scene.prims:
            vao = QOpenGLVertexArrayObject(self)
            vao.create()
            vao.bind()
            bufs = []
            for loc, arr, n in ((0, p["pos"], 3), (1, p["nrm"], 3), (2, p["uv"], 2),
                                (3, p.get("joints"), 4), (4, p.get("weights"), 4)):
                if arr is None:
                    continue
                b = QOpenGLBuffer(QOpenGLBuffer.VertexBuffer)
                b.create()
                b.bind()
                raw = arr.tobytes()
                b.allocate(raw, len(raw))
                prog.enableAttributeArray(loc)
                prog.setAttributeBuffer(loc, 0x1406, 0, n, 0)    # GL_FLOAT
                bufs.append(b)
            ib = QOpenGLBuffer(QOpenGLBuffer.IndexBuffer)
            ib.create()
            ib.bind()
            raw = p["idx"].tobytes()
            ib.allocate(raw, len(raw))
            bufs.append(ib)
            vao.release()
            tex = None
            if p["image"] is not None:
                tex = self._textures.get(p["image"])
                if tex is None:
                    img = QImage()
                    if img.loadFromData(scene.images[p["image"]]):
                        tex = QOpenGLTexture(img.convertToFormat(QImage.Format_RGBA8888))
                        tex.setMinificationFilter(QOpenGLTexture.LinearMipMapLinear)
                        tex.setMagnificationFilter(QOpenGLTexture.Linear)
                        tex.setWrapMode(QOpenGLTexture.Repeat)
                        self._textures[p["image"]] = tex
            self._gpu.append({"vao": vao, "bufs": bufs, "n": len(p["idx"]), "tex": tex, "prim": p})
        prog.release()
        self.scene = scene

    def _release(self):
        for g in self._gpu:
            g["vao"].destroy()
            for b in g["bufs"]:
                b.destroy()
        for t in self._textures.values():
            t.destroy()
        self._gpu, self._textures = [], {}

    def paintGL(self):
        f = self.context().functions()
        bg = qc("field")
        f.glClearColor(bg.redF(), bg.greenF(), bg.blueF(), 1.0)
        f.glClear(0x00004000 | 0x00000100)
        if self._pending is not None:
            scene, self._pending = self._pending, None
            self._upload(scene)
        if not self.scene or not self.prog:
            return
        f.glEnable(0x0B71)
        f.glEnable(0x0BE2)    # BLEND
        f.glBlendFunc(0x0302, 0x0303)
        w, h = self.width(), self.height()
        proj = QMatrix4x4()
        proj.perspective(40.0, w / max(1, h), self.radius * 0.02, self.radius * 60)
        eye = self._eye()
        view = QMatrix4x4()
        view.lookAt(eye, self.target, QVector3D(0, 1, 0))
        anim = self.scene.animations[self.anim_index] if 0 <= self.anim_index < len(self.scene.animations) else None
        t = 0.0
        if anim:
            t = ((time.monotonic() - self.t0) if self.playing else self.t_paused) % anim["length"]
        world = self.scene.pose(anim, t)
        p = self.prog
        p.bind()
        p.setUniformValue("u_vp", proj * view)
        p.setUniformValue("u_light", QVector3D(0.5, 1.0, 0.8))
        p.setUniformValue("u_view", eye - self.target)
        p.setUniformValue1i("u_tex", 0)
        for g in self._gpu:
            pr = g["prim"]
            skinned = pr["skin"] is not None and pr["skin"] < len(self.scene.skins)
            p.setUniformValue1i("u_skinned", 1 if skinned else 0)
            if skinned:
                sk = self.scene.skins[pr["skin"]]
                for j, (node, ibm) in enumerate(zip(sk["joints"], sk["ibm"])):
                    p.setUniformValue(f"u_joints[{j}]", world[node] * ibm)
                p.setUniformValue("u_model", QMatrix4x4())
            else:
                p.setUniformValue("u_model", world[pr["node"]])
            c = pr["color"]
            p.setUniformValue("u_color", QVector4D(c[0], c[1], c[2], c[3] if len(c) > 3 else 1.0))
            p.setUniformValue1i("u_has_tex", 1 if g["tex"] else 0)
            if g["tex"]:
                g["tex"].bind(0)
            g["vao"].bind()
            f.glDrawElements(0x0004, g["n"], 0x1405, VoidPtr(0))    # TRIANGLES, UNSIGNED_INT
            g["vao"].release()
        p.release()

    def paintEvent(self, e):
        super().paintEvent(e)
        ctx = self.context()
        if ctx is None or not ctx.isValid():
            self.failed = True
            self.message = ("The 3D preview needs OpenGL 3.3, which isn't available here. "
                            "Your models are still saved — right-click one → Open folder.")
        if not self.scene or self.failed:
            qp = QPainter(self)
            qp.setPen(qc("dim"))
            qp.drawText(self.rect().adjusted(20, 20, -20, -20), Qt.AlignCenter | Qt.TextWordWrap, self.message)
            qp.end()

    def _eye(self) -> QVector3D:
        yr, pr = math.radians(self.yaw), math.radians(self.pitch)
        return self.target + QVector3D(math.cos(pr) * math.sin(yr), math.sin(pr), math.cos(pr) * math.cos(yr)) * self.dist

    def _tick(self):
        if self.playing and self.isVisible():
            self.update()

    # ---- mouse
    def mousePressEvent(self, e):
        self._drag = (e.position(), e.buttons(), e.modifiers())

    def mouseMoveEvent(self, e):
        if not self._drag:
            return
        last, buttons, mods = self._drag
        d = e.position() - last
        self._drag = (e.position(), buttons, mods)
        if buttons & Qt.RightButton or buttons & Qt.MiddleButton or mods & Qt.ShiftModifier:
            yr = math.radians(self.yaw)
            right = QVector3D(math.cos(yr), 0, -math.sin(yr))
            s = self.dist / max(1, self.height()) * 1.2
            self.target += right * (-d.x() * s) + QVector3D(0, d.y() * s, 0)
        else:
            self.yaw -= d.x() * 0.5
            self.pitch = max(-85.0, min(85.0, self.pitch + d.y() * 0.4))
        self.update()

    def mouseReleaseEvent(self, e):
        self._drag = None

    def mouseDoubleClickEvent(self, e):
        self.reset_view()

    def wheelEvent(self, e):
        self.dist = max(self.radius * 0.3, min(self.radius * 20, self.dist * (0.88 ** (e.angleDelta().y() / 120))))
        self.update()


class MeshyWorker(QThread):
    """Runs one Meshy task (create → wait → download) and reports progress."""
    update = Signal(dict)
    done = Signal(dict)
    failed = Signal(str)

    def __init__(self, kind, body, key, library, title, formats, extra, task_id=None):
        super().__init__()
        self.kind, self.body, self.key, self.library = kind, body, key, library
        self.title, self.formats, self.extra, self.task_id = title, formats, extra, task_id
        self.stop = False

    def run(self):
        try:
            entry = meshy_run(self.kind, self.body, self.key, self.library, self.title,
                              on_update=self.update.emit, cancelled=lambda: self.stop,
                              formats=self.formats, extra=self.extra, task_id=self.task_id)
            self.done.emit(entry)
        except ApiError as e:
            self.failed.emit(str(e))
        except Exception as e:  # noqa: BLE001
            self.failed.emit(f"{type(e).__name__}: {e}")


class ImageSlot(QLabel):
    """A small square that holds one input image (click to pick a file, or drop one)."""
    changed = Signal()

    def __init__(self, text="Click or drop an image", size=148):
        super().__init__()
        self.data: bytes | None = None
        self.empty_text = text
        self.setFixedSize(size, size)
        self.setAlignment(Qt.AlignCenter)
        self.setWordWrap(True)
        self.setObjectName("slot")
        self.setAcceptDrops(True)
        self.setCursor(Qt.PointingHandCursor)
        self.setStyleSheet(f"QLabel#slot {{ border: 1px dashed {T['dim']}; }}")
        self.set_data(None)

    def set_data(self, data: bytes | None):
        self.data = data
        if data:
            pm = QPixmap()
            pm.loadFromData(data)
            self.setPixmap(pm.scaled(self.width() - 6, self.height() - 6, Qt.KeepAspectRatio, Qt.SmoothTransformation))
            self.setToolTip("Click to replace, right-click to clear.")
        else:
            self.setPixmap(QPixmap())
            self.setText(self.empty_text)
            self.setToolTip("")
        self.changed.emit()

    def mousePressEvent(self, e):
        if e.button() == Qt.RightButton:
            self.set_data(None)
            return
        fn, _ = QFileDialog.getOpenFileName(self, "Pick an image", str(Path.home()),
                                            "Images (*.png *.jpg *.jpeg *.webp)")
        if fn:
            try:
                self.set_data(Path(fn).read_bytes())
            except OSError:
                pass

    def dragEnterEvent(self, e):
        if e.mimeData().hasUrls() or e.mimeData().hasImage():
            e.acceptProposedAction()

    def dropEvent(self, e):
        for u in e.mimeData().urls():
            if u.isLocalFile():
                try:
                    self.set_data(Path(u.toLocalFile()).read_bytes())
                    return
                except OSError:
                    pass


class ThreeDTab(QWidget):
    """Meshy: turn images or text into 3D models, then retexture, remesh, rig and animate them."""
    MODES = [("image", "Image → 3D"), ("multi", "Several views → 3D"), ("text", "Text → 3D"),
             ("retexture", "Retexture a model"), ("remesh", "Remesh / convert a model"),
             ("rig", "Rig a character"), ("animate", "Animate a rigged character"),
             ("motion", "Text → motion (custom animation)")]

    def __init__(self, win: "MainWindow"):
        super().__init__()
        self.win, self.cfg = win, win.cfg
        self.jobs: list[dict] = []
        self.anim_lib: list[dict] = []
        self._anim_loading = False
        self.current: dict | None = None
        split = QSplitter(Qt.Horizontal, self)
        QHBoxLayout(self).addWidget(split)

        # ---------------- left: what to make
        left_inner = QWidget()
        ll = QVBoxLayout(left_inner)
        ll.setContentsMargins(0, 0, 6, 0)
        top = QHBoxLayout()
        top.addWidget(labelled("Make with Meshy"))
        top.addStretch(1)
        self.credits = QLabel("")
        self.credits.setObjectName("dim")
        top.addWidget(self.credits)
        rb = QToolButton()
        rb.setText("↻")
        rb.setToolTip("Refresh your Meshy credit balance")
        rb.clicked.connect(self.refresh_balance)
        top.addWidget(rb)
        ll.addLayout(top)
        self.mode = QComboBox()
        for key, name in self.MODES:
            self.mode.addItem(name, key)
        ll.addWidget(self.mode)

        # inputs
        self.in_box = QGroupBox("Input")
        il = QVBoxLayout(self.in_box)
        self.slot = ImageSlot("Click or drop an image — or right-click one on the Images tab → Make 3D model")
        srow = QHBoxLayout()
        srow.addWidget(self.slot)
        srow.addStretch(1)
        self.slot_row = QWidget()
        self.slot_row.setLayout(srow)
        srow.setContentsMargins(0, 0, 0, 0)
        il.addWidget(self.slot_row)
        self.multi = [ImageSlot(t, 92) for t in ("Front", "View 2", "View 3", "View 4")]
        mrow = QHBoxLayout()
        mrow.setContentsMargins(0, 0, 0, 0)
        for s in self.multi:
            mrow.addWidget(s)
        mrow.addStretch(1)
        self.multi_row = QWidget()
        self.multi_row.setLayout(mrow)
        il.addWidget(self.multi_row)
        self.prompt = QPlainTextEdit()
        self.prompt.setPlaceholderText("Describe the object, e.g. “a brass desk lamp shaped like a goose, 1950s atomic style”")
        self.prompt.setMaximumHeight(90)
        il.addWidget(self.prompt)
        self.source_label = QLabel("")
        self.source_label.setWordWrap(True)
        self.source_label.setObjectName("dim")
        il.addWidget(self.source_label)
        self.motion_prompt = self.prompt   # same box; the placeholder changes with the mode
        ll.addWidget(self.in_box)

        # generation options (image/multi/text)
        self.gen_box = QGroupBox("Model")
        gf = QFormLayout(self.gen_box)
        self.ai_model = QComboBox()
        self.topology = QComboBox()
        self.topology.addItem("Triangles", "triangle")
        self.topology.addItem("Quads", "quad")
        self.polycount = QSpinBox()
        self.polycount.setRange(100, 300000)
        self.polycount.setSingleStep(5000)
        self.polycount.setValue(int(self.cfg.get("meshy_polycount", 30000)))
        self.remesh_cb = QCheckBox("Remesh (clean topology at the polycount above)")
        self.remesh_cb.setChecked(True)
        self.geo_res = QComboBox()
        self.geo_res.addItem("Standard", "standard")
        self.geo_res.addItem("Ultra 2K (+5 credits)", "2k")
        self.geo_res.addItem("Ultra 4K (+5 credits)", "4k")
        self.pose = QComboBox()
        for n, v in (("As drawn", ""), ("A-pose (for rigging)", "a-pose"), ("T-pose (for rigging)", "t-pose")):
            self.pose.addItem(n, v)
        self.low_poly = QCheckBox("Also make a low-poly version (+10 credits, Meshy 7.5)")
        self.enhance = QCheckBox("Enhance the input image")
        self.enhance.setChecked(True)
        gf.addRow("AI model", self.ai_model)
        gf.addRow("Topology", self.topology)
        gf.addRow("Polycount", self.polycount)
        gf.addRow("", self.remesh_cb)
        gf.addRow("Geometry", self.geo_res)
        gf.addRow("Pose", self.pose)
        gf.addRow("", self.low_poly)
        gf.addRow("", self.enhance)
        ll.addWidget(self.gen_box)

        # texture options (image/multi/text/retexture)
        self.tex_box = QGroupBox("Texture")
        tf = QFormLayout(self.tex_box)
        self.texture = QCheckBox("Texture the model")
        self.texture.setChecked(True)
        self.tex_model = QComboBox()
        self.tex_res = QComboBox()
        self.tex_res.addItem("2K", "2k")
        self.tex_res.addItem("4K", "4k")
        self.tex_res.addItem("8K (+5 credits)", "8k")
        self.pbr = QCheckBox("PBR maps (metallic, roughness, normal)")
        self.no_light = QCheckBox("Remove baked-in lighting")
        self.no_light.setChecked(True)
        self.orig_uv = QCheckBox("Keep the model's own UVs")
        self.orig_uv.setChecked(True)
        self.tex_prompt = QLineEdit()
        self.tex_prompt.setPlaceholderText("optional — describe the surface, e.g. “weathered red paint, chrome trim”")
        self.tex_image = ImageSlot("Style image (optional)", 92)
        tf.addRow("", self.texture)
        tf.addRow("Texture model", self.tex_model)
        tf.addRow("Resolution", self.tex_res)
        tf.addRow("", self.pbr)
        tf.addRow("", self.no_light)
        tf.addRow("", self.orig_uv)
        tf.addRow("Texture prompt", self.tex_prompt)
        tf.addRow("Style image", self.tex_image)
        ll.addWidget(self.tex_box)

        # rigging
        self.rig_box = QGroupBox("Rig")
        rf = QFormLayout(self.rig_box)
        self.rig_type = QComboBox()
        self.rig_type.addItem("Biped (humanoid)", "biped")
        self.rig_type.addItem("Quadruped (four legs)", "quadruped")
        self.rig_height = QDoubleSpinBox()
        self.rig_height.setRange(0.1, 20.0)
        self.rig_height.setValue(1.7)
        self.rig_height.setSuffix(" m")
        self.skeleton = QComboBox()
        for n, v in MESHY_SKELETONS:
            self.skeleton.addItem(n, v)
        self.fingers = QCheckBox("Include finger bones")
        rf.addRow("Body", self.rig_type)
        rf.addRow("Height", self.rig_height)
        rf.addRow("Skeleton", self.skeleton)
        rf.addRow("", self.fingers)
        ll.addWidget(self.rig_box)

        # animation library
        self.anim_box = QGroupBox("Animations (pick up to 10 — they're joined into one file)")
        al = QVBoxLayout(self.anim_box)
        ar = QHBoxLayout()
        self.anim_search = QLineEdit()
        self.anim_search.setPlaceholderText("Search: walk, dance, punch, sit…")
        self.anim_cat = QComboBox()
        self.anim_cat.addItem("All", "")
        ar.addWidget(self.anim_search, 1)
        ar.addWidget(self.anim_cat)
        al.addLayout(ar)
        self.anim_list = QListWidget()
        self.anim_list.setSelectionMode(QListWidget.MultiSelection)
        self.anim_list.setMinimumHeight(160)
        al.addWidget(self.anim_list)
        self.fps = QComboBox()
        for n, v in (("Original frame rate", 0), ("24 fps", 24), ("25 fps", 25), ("30 fps", 30), ("60 fps", 60)):
            self.fps.addItem(n, v)
        self.usdz = QCheckBox("Also make a USDZ (Apple AR)")
        prow = QHBoxLayout()
        prow.addWidget(self.fps)
        prow.addWidget(self.usdz)
        prow.addStretch(1)
        al.addLayout(prow)
        ll.addWidget(self.anim_box)

        # motion
        self.motion_box = QGroupBox("Motion")
        mf = QFormLayout(self.motion_box)
        self.motion_mode = QComboBox()
        self.motion_mode.addItem("Prime — best quality, FBX (10 credits)", "prime")
        self.motion_mode.addItem("Swift — quick, BVH (3 credits)", "swift")
        self.motion_len = QDoubleSpinBox()
        self.motion_len.setRange(2.0, 10.0)
        self.motion_len.setSingleStep(0.5)
        self.motion_len.setValue(4.0)
        self.motion_len.setSuffix(" s")
        self.motion_apply = QCheckBox("Apply it to the selected rigged character (+3 credits)")
        self.motion_apply.setChecked(True)
        mf.addRow("Mode", self.motion_mode)
        mf.addRow("Length", self.motion_len)
        mf.addRow("", self.motion_apply)
        ll.addWidget(self.motion_box)

        # output
        self.out_box = QGroupBox("Download")
        of = QVBoxLayout(self.out_box)
        frow = QHBoxLayout()
        self.fmt_checks = {}
        saved = set(self.cfg.get("meshy_formats", ["glb"]))
        for f in MESHY_REMESH_FORMATS:
            cb = QCheckBox(f.upper())
            cb.setChecked(f in saved or f == "glb")
            if f == "glb":
                cb.setEnabled(False)
                cb.setToolTip("Always kept — it's what the viewer shows.")
            self.fmt_checks[f] = cb
            frow.addWidget(cb)
        frow.addStretch(1)
        of.addLayout(frow)
        self.title = QLineEdit()
        self.title.setPlaceholderText("Name in your library (optional)")
        of.addWidget(self.title)
        ll.addWidget(self.out_box)
        ll.addStretch(1)

        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setFrameShape(QFrame.NoFrame)
        scroll.setWidget(left_inner)
        left = QWidget()
        lv = QVBoxLayout(left)
        lv.setContentsMargins(0, 0, 0, 0)
        lv.addWidget(scroll, 1)
        go = QHBoxLayout()
        self.cost = QLabel("")
        self.cost.setObjectName("dim")
        go.addWidget(self.cost, 1)
        self.go_btn = QPushButton("Make it")
        self.go_btn.setObjectName("generate")
        self.go_btn.clicked.connect(self.start)
        go.addWidget(self.go_btn)
        lv.addLayout(go)
        self.jobs_list = QListWidget()
        self.jobs_list.setMaximumHeight(96)
        self.jobs_list.setToolTip("Running Meshy tasks. Right-click to stop watching one.")
        self.jobs_list.setContextMenuPolicy(Qt.CustomContextMenu)
        self.jobs_list.customContextMenuRequested.connect(self.job_menu)
        self.jobs_list.hide()
        lv.addWidget(self.jobs_list)
        split.addWidget(left)

        # ---------------- right: viewer + library
        right = QSplitter(Qt.Vertical)
        vw = QWidget()
        vl = QVBoxLayout(vw)
        vl.setContentsMargins(0, 0, 0, 0)
        self.viewer = ModelView()
        self.viewer.message = ("Your 3D models show up here.\nDrag to spin · wheel to zoom · "
                               "right-drag to move · double-click to reset.")
        vl.addWidget(self.viewer, 1)
        vb = QHBoxLayout()
        self.model_info = QLabel("")
        self.model_info.setObjectName("dim")
        vb.addWidget(self.model_info, 1)
        self.clip = QComboBox()
        self.clip.setMinimumWidth(160)
        self.clip.hide()
        self.clip.currentIndexChanged.connect(lambda i: self.viewer.set_clip(i))
        self.play = QPushButton("Pause")
        self.play.hide()
        self.play.clicked.connect(self.toggle_play)
        self.viewer.clips_changed.connect(self.on_clips)
        reset = QPushButton("Reset view")
        reset.clicked.connect(self.viewer.reset_view)
        vb.addWidget(self.clip)
        vb.addWidget(self.play)
        vb.addWidget(reset)
        vl.addLayout(vb)
        right.addWidget(vw)

        lw = QWidget()
        lib = QVBoxLayout(lw)
        lib.setContentsMargins(0, 0, 0, 0)
        lh = QHBoxLayout()
        lh.addWidget(labelled("Your models"))
        lh.addStretch(1)
        for text, slot in (("Open…", self.import_model), ("Folder", self.open_folder)):
            b = QPushButton(text)
            b.clicked.connect(slot)
            lh.addWidget(b)
        lib.addLayout(lh)
        self.library_list = QListWidget()
        self.library_list.setViewMode(QListWidget.IconMode)
        self.library_list.setIconSize(QSize(96, 96))
        self.library_list.setResizeMode(QListWidget.Adjust)
        self.library_list.setMovement(QListWidget.Static)
        self.library_list.setWordWrap(True)
        self.library_list.setGridSize(QSize(124, 140))
        self.library_list.currentItemChanged.connect(lambda *_: self.show_selected())
        self.library_list.setContextMenuPolicy(Qt.CustomContextMenu)
        self.library_list.customContextMenuRequested.connect(self.library_menu)
        lib.addWidget(self.library_list, 1)
        right.addWidget(lw)
        right.setStretchFactor(0, 3)
        right.setStretchFactor(1, 2)
        split.addWidget(right)
        split.setStretchFactor(0, 2)
        split.setStretchFactor(1, 3)
        split.setSizes([460, 760])

        for w in (self.texture, self.pbr, self.low_poly, self.remesh_cb, self.motion_apply):
            w.toggled.connect(self.update_cost)
        for w in (self.ai_model, self.tex_res, self.geo_res, self.motion_mode, self.tex_model):
            w.currentIndexChanged.connect(self.update_cost)
        self.anim_list.itemSelectionChanged.connect(self.on_anim_pick)
        self.anim_search.textChanged.connect(self.fill_anims)
        self.anim_cat.currentIndexChanged.connect(self.fill_anims)
        self.mode.currentIndexChanged.connect(self.on_mode)
        self.mode.setCurrentIndex(max(0, [k for k, _ in self.MODES].index(self.cfg.get("meshy_mode", "image"))))
        self.on_mode()
        self.reload_library()
        QTimer.singleShot(400, self.resume_pending)

    # ---------------- paths / config
    def key(self) -> str:
        return self.cfg.get("meshy_key", "").strip()

    def models_dir(self) -> Path:
        d = self.cfg.get("meshy_dir")
        return Path(d).expanduser() if d else self.win.image_tab.output_dir() / "3D"

    def library(self) -> ModelLibrary:
        return ModelLibrary(self.models_dir())

    def require_key(self) -> str | None:
        if not self.key():
            self.win.open_settings(page="Meshy")
        return self.key() or None

    # ---------------- modes
    def kind(self) -> str:
        return self.mode.currentData()

    def on_mode(self):
        k = self.kind()
        self.cfg.set("meshy_mode", k)
        group = "retexture" if k == "retexture" else "gen"
        if getattr(self, "_tex_group", None) != group:
            store = self.__dict__.setdefault("_tex_texts", {})
            if getattr(self, "_tex_group", None):
                store[self._tex_group] = self.tex_prompt.text()
            self.tex_prompt.setText(store.get(group, ""))
            self._tex_group = group
        gen = k in ("image", "multi", "text")
        self.slot_row.setVisible(k == "image")
        self.multi_row.setVisible(k == "multi")
        self.prompt.setVisible(k in ("text", "motion"))
        self.prompt.setPlaceholderText(
            "Describe the motion, e.g. “a cheerful wave, then a little bow”" if k == "motion" else
            "Describe the object, e.g. “a brass desk lamp shaped like a goose, 1950s atomic style”")
        self.source_label.setVisible(k in ("retexture", "remesh", "rig", "animate") or k == "motion")
        self.gen_box.setVisible(gen or k == "remesh")
        for w in (self.ai_model, self.remesh_cb, self.geo_res, self.pose, self.low_poly, self.enhance):
            row_visible(w, gen)
        row_visible(self.low_poly, k == "text")
        row_visible(self.enhance, k in ("image", "multi"))
        self.tex_box.setVisible(gen or k == "retexture")
        row_visible(self.texture, gen)
        row_visible(self.tex_model, k in ("text", "multi", "retexture"))
        row_visible(self.orig_uv, k == "retexture")
        self.tex_prompt.setPlaceholderText(
            "describe the new look, e.g. “rusty sci-fi armour with glowing blue seams”" if k == "retexture"
            else "optional — describe the surface, e.g. “weathered red paint, chrome trim”")
        self.rig_box.setVisible(k == "rig")
        self.anim_box.setVisible(k == "animate")
        self.motion_box.setVisible(k == "motion")
        self.out_box.setVisible(k not in ("motion",))
        self.ai_model.blockSignals(True)
        self.ai_model.clear()
        self.ai_model.addItems(MESHY_MODELS_TEXT if k == "text" else MESHY_MODELS_IMAGE)
        self.ai_model.blockSignals(False)
        self.tex_model.blockSignals(True)
        self.tex_model.clear()
        self.tex_model.addItems(MESHY_RETEXTURE_MODELS if k == "retexture" else MESHY_TEXTURE_MODELS)
        self.tex_model.blockSignals(False)
        self.go_btn.setText({"image": "Make 3D model", "multi": "Make 3D model", "text": "Make 3D model",
                             "retexture": "Retexture", "remesh": "Remesh", "rig": "Rig it",
                             "animate": "Animate", "motion": "Make motion"}[k])
        if k == "animate" and not self.anim_lib and not self._anim_loading:
            self.load_anims()
        self.update_source()
        self.update_cost()

    def update_source(self):
        k = self.kind()
        e = self.current
        if k not in ("retexture", "remesh", "rig", "animate", "motion"):
            return
        if not e:
            msg = "Pick a model in “Your models” on the right first."
        else:
            msg = f"Using: <b>{html.escape(e.get('title', 'model'))}</b>"
            if k == "animate" and e.get("kind") != "rig":
                msg += " — <span style='color:%s'>animations need a rigged character (use “Rig a character” first).</span>" % T["bad"]
            elif k == "animate" and not ModelLibrary.task_alive(e):
                msg += " — <span style='color:%s'>its Meshy task has expired (3 days); rig it again.</span>" % T["bad"]
            elif k == "motion":
                msg = ("The motion will be saved on its own." if not self.motion_apply.isChecked() or not e or e.get("kind") != "rig"
                       else msg + " (rigged — the motion will be applied to it)")
        if k == "motion" and (not e or e.get("kind") != "rig"):
            msg = "Pick a rigged character on the right to apply the motion to it, or untick “Apply it”."
        self.source_label.setText(msg)

    # ---------------- cost / balance
    def options(self) -> dict:
        return {"ai_model": self.ai_model.currentText(), "should_texture": self.texture.isChecked(),
                "texture_resolution": self.tex_res.currentData(), "geometry_resolution": self.geo_res.currentData(),
                "add_low_poly": self.low_poly.isChecked() and self.kind() == "text",
                "action_ids": [i.data(Qt.UserRole) for i in self.anim_list.selectedItems()],
                "mode": self.motion_mode.currentData()}

    def update_cost(self, *_):
        k = self.kind()
        c = meshy_cost(k, self.options())
        if k == "motion" and self.motion_apply.isChecked():
            c += 3
        self.cost.setText(f"≈ {c} Meshy credits")
        self.update_source()

    def refresh_balance(self, quiet=False):
        if not self.key():
            self.credits.setText("no Meshy key")
            self.win.meshy_credits = None
            self.win.update_account_label()
            return

        def ok(b):
            total = b.get("balance")
            if total is None:
                total = (b.get("monthly_credits") or 0) + (b.get("permanent_credits") or 0)
            self.credits.setText(f"{int(total):,} credits")
            self.win.meshy_credits = int(total)
            self.win.update_account_label()

        def err(m):
            self.credits.setText("credits: ?")
            self.win.meshy_credits = None
            self.win.update_account_label()
            if not quiet:
                self.win.error("Meshy", m)
        self.win._run(meshy_balance, self.key(), on_ok=ok, on_err=err)

    # ---------------- animation library
    def load_anims(self):
        if not self.key():
            return
        self._anim_loading = True
        self.anim_list.clear()
        self.anim_list.addItem("Loading Meshy's animation library…")

        def ok(items):
            self._anim_loading = False
            self.anim_lib = items
            cats = sorted({str(a.get("category") or "") for a in items if a.get("category")})
            self.anim_cat.blockSignals(True)
            self.anim_cat.clear()
            self.anim_cat.addItem("All", "")
            for c in cats:
                self.anim_cat.addItem(c, c)
            self.anim_cat.blockSignals(False)
            self.fill_anims()

        def err(m):
            self._anim_loading = False
            self.anim_list.clear()
            self.anim_list.addItem(f"Couldn't load animations: {m}")
        self.win._run(meshy_animation_library, self.key(), on_ok=ok, on_err=err)

    def fill_anims(self, *_):
        chosen = {i.data(Qt.UserRole) for i in self.anim_list.selectedItems()}
        q = self.anim_search.text().strip().lower()
        cat = self.anim_cat.currentData() or ""
        rig = (self.current or {}).get("animation_type", "")
        self.anim_list.blockSignals(True)
        self.anim_list.clear()
        for a in self.anim_lib:
            name = str(a.get("name") or a.get("key") or a.get("action_id"))
            if q and q not in name.lower() and q not in str(a.get("sub_category", "")).lower():
                continue
            if cat and a.get("category") != cat:
                continue
            if rig and a.get("rig_type") and str(a["rig_type"]).lower() != rig:
                continue
            sub = a.get("sub_category") or a.get("category") or ""
            it = QListWidgetItem(f"{name}" + (f"   ·  {sub}" if sub else ""))
            it.setData(Qt.UserRole, a.get("action_id"))
            it.setToolTip(f"{a.get('category', '')} / {a.get('sub_category', '')}")
            self.anim_list.addItem(it)
            if a.get("action_id") in chosen:
                it.setSelected(True)
        self.anim_list.blockSignals(False)
        self.on_anim_pick()

    def on_anim_pick(self):
        sel = self.anim_list.selectedItems()
        if len(sel) > 10:
            for it in sel[10:]:
                it.setSelected(False)
            self.win.flash("Meshy joins at most 10 animations per file.")
        self.update_cost()

    # ---------------- inputs from elsewhere
    def set_image(self, data: bytes, title=""):
        self.mode.setCurrentIndex(0)
        self.slot.set_data(data)
        if title:
            self.title.setText(title)

    def set_views(self, images: list[bytes], title=""):
        self.mode.setCurrentIndex(1)
        for s, d in zip(self.multi, images[:4] + [None] * (4 - min(4, len(images)))):
            s.set_data(d)
        if title:
            self.title.setText(title)

    # ---------------- build requests
    def formats(self) -> list[str]:
        return [f for f, cb in self.fmt_checks.items() if cb.isChecked()]

    def _source_ref(self, body: dict, allow_url=True):
        """input_task_id while the task lives on Meshy, else upload the local GLB as a data URI."""
        e = self.current
        if not e:
            raise ApiError("Pick a model in “Your models” first.")
        if ModelLibrary.task_alive(e) and e.get("kind") not in ("motion", "imported"):
            body["input_task_id"] = e["task_id"]
            return
        glb = Path(e["dir"]) / "model.glb"
        if not allow_url or not glb.is_file():
            raise ApiError("That model's Meshy task has expired, so it can't be used for this.")
        data = glb.read_bytes()
        if len(data) > 30 * 1024 * 1024:
            raise ApiError("That model is too big to upload again (over 30 MB).")
        body["model_url"] = data_uri(data, "model/gltf-binary")

    def build(self) -> tuple[str, dict, str, dict]:
        k = self.kind()
        o = self.options()
        fm = [f for f in self.formats() if f in MESHY_FORMATS]
        title = self.title.text().strip()
        extra = {}
        body: dict = {}
        if k in ("image", "multi", "text"):
            body.update({"ai_model": o["ai_model"], "topology": self.topology.currentData(),
                         "target_polycount": self.polycount.value(), "should_remesh": self.remesh_cb.isChecked(),
                         "should_texture": o["should_texture"], "target_formats": fm})
            if o["geometry_resolution"] != "standard":
                body["geometry_resolution"] = o["geometry_resolution"]
            if self.pose.currentData():
                body["pose_mode"] = self.pose.currentData()
            if o["should_texture"]:
                body.update({"enable_pbr": self.pbr.isChecked(), "texture_resolution": o["texture_resolution"]})
                if self.tex_prompt.text().strip():
                    body["texture_prompt"] = self.tex_prompt.text().strip()[:800]
                elif self.tex_image.data:
                    body["texture_image_url"] = image_data_uri(self.tex_image.data)
                if k in ("text", "multi"):
                    body["texture_model"] = self.tex_model.currentText()
            if k == "image":
                if not self.slot.data:
                    raise ApiError("Add an image first (click the box, drop a file, or send one from the Images tab).")
                body["image_url"] = image_data_uri(self.slot.data)
                body["image_enhancement"] = self.enhance.isChecked()
                body["remove_lighting"] = self.no_light.isChecked()
                title = title or "Image to 3D"
            elif k == "multi":
                views = [s.data for s in self.multi if s.data]
                if not views:
                    raise ApiError("Add at least one view (the first box is the front).")
                body["image_urls"] = [image_data_uri(d) for d in views]
                body["image_enhancement"] = self.enhance.isChecked()
                body["remove_lighting"] = self.no_light.isChecked()
                title = title or "Multi-view 3D"
            else:
                prompt = self.prompt.toPlainText().strip()
                if not prompt:
                    raise ApiError("Describe what to make first.")
                body["prompt"] = prompt[:800]
                if o["add_low_poly"]:
                    body["add_low_poly"] = True
                title = title or prompt[:40]
        elif k == "retexture":
            self._source_ref(body)
            style = self.tex_prompt.text().strip()
            if style:
                body["text_style_prompt"] = style[:800]
            elif self.tex_image.data:
                body["image_style_url"] = image_data_uri(self.tex_image.data)
            else:
                raise ApiError("Describe the new look (texture prompt) or add a style image.")
            body.update({"ai_model": self.tex_model.currentText(), "enable_original_uv": self.orig_uv.isChecked(),
                         "enable_pbr": self.pbr.isChecked(), "texture_resolution": o["texture_resolution"],
                         "remove_lighting": self.no_light.isChecked(), "target_formats": fm})
            title = title or f"{self.current.get('title', 'model')} (retextured)"
        elif k == "remesh":
            self._source_ref(body)
            body.update({"target_formats": self.formats(), "topology": self.topology.currentData(),
                         "target_polycount": self.polycount.value()})
            title = title or f"{self.current.get('title', 'model')} (remeshed)"
        elif k == "rig":
            self._source_ref(body)
            body.update({"animation_type": self.rig_type.currentData(), "height_meters": self.rig_height.value(),
                         "skeleton_template": self.skeleton.currentData(), "include_fingers": self.fingers.isChecked()})
            extra["animation_type"] = self.rig_type.currentData()
            title = title or f"{self.current.get('title', 'model')} (rigged)"
        elif k == "animate":
            e = self.current
            if not e or e.get("kind") != "rig":
                raise ApiError("Pick a rigged character first (make one with “Rig a character”).")
            if not ModelLibrary.task_alive(e):
                raise ApiError("That rig's Meshy task has expired (3 days). Rig the model again, then animate.")
            ids = o["action_ids"]
            if not ids:
                raise ApiError("Pick at least one animation from the list.")
            body["rig_task_id"] = e["task_id"]
            if len(ids) == 1:
                body["action_id"] = ids[0]
            else:
                body["action_ids"] = ids
            if self.fps.currentData():
                body["post_process"] = {"operation_type": "change_fps", "fps": self.fps.currentData()}
            elif self.usdz.isChecked():
                body["post_process"] = {"operation_type": "fbx2usdz"}
            names = [i.text().split("   ·")[0] for i in self.anim_list.selectedItems()]
            extra.update({"animation_type": e.get("animation_type", ""), "rig_task_id": e["task_id"]})
            title = title or f"{e.get('title', 'model')} – {', '.join(names)[:40]}"
        elif k == "motion":
            prompt = self.prompt.toPlainText().strip()
            if not prompt:
                raise ApiError("Describe the motion first.")
            body = {"prompt": prompt[:400], "mode": self.motion_mode.currentData(),
                    "duration": round(self.motion_len.value() * 2) / 2}
            if self.motion_apply.isChecked():
                e = self.current
                if not e or e.get("kind") != "rig":
                    raise ApiError("Pick a rigged character to apply the motion to, or untick “Apply it”.")
                if e.get("animation_type", "biped") != "biped":
                    raise ApiError("Meshy applies text motions to biped (humanoid) rigs only.")
                if not ModelLibrary.task_alive(e):
                    raise ApiError("That rig's Meshy task has expired (3 days). Rig the model again first.")
                extra["apply_to"] = e["task_id"]
                extra["apply_title"] = e.get("title", "model")
            title = title or f"Motion – {prompt[:36]}"
        return k, body, title, extra

    # ---------------- run
    def start(self):
        if not self.require_key():
            return
        try:
            kind, body, title, extra = self.build()
        except ApiError as e:
            self.win.error("Meshy", str(e))
            return
        self.cfg.set("meshy_formats", self.formats())
        self.cfg.set("meshy_polycount", self.polycount.value())
        self.cfg.save()
        self.launch(kind, body, title, extra)
        self.title.clear()

    def launch(self, kind, body, title, extra, task_id=None):
        apply_to = extra.pop("apply_to", None) if extra else None
        apply_title = extra.pop("apply_title", "") if extra else ""
        w = MeshyWorker(kind, body, self.key(), self.library(), title, self.formats(), extra, task_id)
        job = {"worker": w, "kind": kind, "title": title, "task_id": task_id, "started": time.monotonic(),
               "item": QListWidgetItem(f"{MESHY_KIND_NAMES[kind]}: {title} — starting…"),
               "extra": extra, "apply_to": apply_to, "apply_title": apply_title}
        self.jobs.append(job)
        self.jobs_list.addItem(job["item"])
        self.jobs_list.show()
        w.update.connect(lambda t, j=job: self.on_update(j, t))
        w.done.connect(lambda e, j=job: self.on_done(j, e))
        w.failed.connect(lambda m, j=job: self.on_failed(j, m))
        w.finished.connect(lambda j=job: self.finish_job(j))
        self.win.busy("meshy", True)
        self.win.status(f"Meshy: {MESHY_KIND_NAMES[kind]} started…")
        w.start()

    def on_update(self, job, task):
        if task.get("id") and not job["task_id"]:
            job["task_id"] = task["id"]
            pend = self.cfg.get("meshy_pending", [])
            pend.append({"kind": job["kind"], "task_id": task["id"], "title": job["title"],
                         "extra": job["extra"], "apply_to": job["apply_to"], "apply_title": job["apply_title"],
                         "formats": self.formats(), "at": time.time()})
            self.cfg.set("meshy_pending", pend)
            self.cfg.save()
        st = str(task.get("status", "")).replace("_", " ").lower()
        pct = task.get("progress")
        secs = int(time.monotonic() - job["started"])
        job["item"].setText(f"{MESHY_KIND_NAMES[job['kind']]}: {job['title']} — {st}"
                            + (f" {pct}%" if pct not in (None, "") else "") + f" · {ImageTab.fmt_secs(secs)}")

    def _drop_pending(self, task_id):
        pend = [p for p in self.cfg.get("meshy_pending", []) if p.get("task_id") != task_id]
        self.cfg.set("meshy_pending", pend)
        self.cfg.save()

    def on_done(self, job, entry):
        self._drop_pending(job["task_id"])
        self.win.mascot("done")
        credits = f" ({entry['credits']} credits)" if entry.get("credits") else ""
        self.win.flash(f"Meshy: “{entry['title']}” is ready{credits}.")
        self.reload_library(select=entry["dir"])
        self.refresh_balance(quiet=True)
        if job["kind"] == "motion" and job.get("apply_to"):
            body = {"rig_task_id": job["apply_to"], "motion_task_id": entry["task_id"]}
            self.launch("animate", body, f"{job['apply_title']} – {job['title'].replace('Motion – ', '')}",
                        {"rig_task_id": job["apply_to"], "animation_type": "biped"})

    def on_failed(self, job, msg):
        if not msg.startswith("Stopped"):
            self._drop_pending(job["task_id"])
            self.win.mascot("error", 8)
            self.win.error("Meshy", f"{MESHY_KIND_NAMES[job['kind']]} “{job['title']}” failed:\n{msg}")
        else:
            self.win.flash(msg)

    def finish_job(self, job):
        if job in self.jobs:
            self.jobs.remove(job)
            self.jobs_list.takeItem(self.jobs_list.row(job["item"]))
        self.jobs_list.setVisible(bool(self.jobs))
        if not self.jobs:
            self.win.busy("meshy", False)

    def job_menu(self, pos):
        it = self.jobs_list.itemAt(pos)
        job = next((j for j in self.jobs if j["item"] is it), None)
        if not job:
            return
        m = QMenu(self)
        m.addAction("Stop watching (keeps running on Meshy; picked up again next start)",
                    lambda: setattr(job["worker"], "stop", True))

        def cancel():
            job["worker"].stop = True
            if job["task_id"]:
                self._drop_pending(job["task_id"])
                self.win._run(meshy_delete, job["kind"], job["task_id"], self.key(),
                              on_err=lambda msg: self.win.flash(f"Meshy wouldn't delete it: {msg}"))
        m.addAction("Cancel and delete on Meshy", cancel)
        m.exec(self.jobs_list.mapToGlobal(pos))

    def resume_pending(self):
        """Tasks still running when Gerät closed: keep waiting for them."""
        if not self.key():
            return
        keep = []
        for p in self.cfg.get("meshy_pending", []):
            if time.time() - p.get("at", 0) > 3 * 86400:
                continue
            keep.append(p)
            if any(j["task_id"] == p["task_id"] for j in self.jobs):
                continue
            extra = dict(p.get("extra") or {})
            if p.get("apply_to"):
                extra.update({"apply_to": p["apply_to"], "apply_title": p.get("apply_title", "")})
            self.launch(p["kind"], {}, p["title"], extra, task_id=p["task_id"])
        self.cfg.set("meshy_pending", keep)

    # ---------------- library
    def reload_library(self, select: str | None = None):
        cur = select or (self.current or {}).get("dir")
        self.library_list.blockSignals(True)
        self.library_list.clear()
        for e in self.library().entries():
            it = QListWidgetItem(e.get("title", "model"))
            thumb = Path(e["dir"]) / "thumbnail.png"
            pm = QPixmap(str(thumb)) if thumb.is_file() else QPixmap()
            if pm.isNull():
                pm = goose_pixmap("idle", 96, bg=T["bg"])
            it.setIcon(QIcon(pm.scaled(96, 96, Qt.KeepAspectRatio, Qt.SmoothTransformation)))
            tip = f"{MESHY_KIND_NAMES.get(e.get('kind'), 'Imported')} · {time.strftime('%d %b %Y %H:%M', time.localtime(e.get('created', 0)))}"
            if e.get("credits"):
                tip += f" · {e['credits']} credits"
            if e.get("kind") == "rig":
                tip += f"\nRigged ({e.get('animation_type', 'biped')})"
            tip += "\nMeshy task still live (can be chained)" if ModelLibrary.task_alive(e) else ""
            it.setToolTip(tip)
            it.setData(Qt.UserRole, e)
            self.library_list.addItem(it)
            if cur and e["dir"] == cur:
                self.library_list.setCurrentItem(it)
        self.library_list.blockSignals(False)
        self.show_selected()

    def show_selected(self):
        it = self.library_list.currentItem()
        e = it.data(Qt.UserRole) if it else None
        self.current = e
        if not e:
            self.viewer.set_model(None)
            self.model_info.setText("")
            self.update_source()
            return
        d = Path(e["dir"])
        glb = d / "model.glb"
        if not glb.is_file():
            glbs = sorted(d.glob("*.glb"))
            glb = glbs[0] if glbs else None
        if glb:
            data = glb.read_bytes()
            self.viewer.set_model(data)
            info = f"{e.get('title', '')} · " + (f"{len(data) / 1048576:.1f} MB" if len(data) > 1048576
                                                    else f"{max(1, len(data) // 1024)} KB")
            if self.viewer._pending is not None:
                tris = sum(len(p["idx"]) // 3 for p in self.viewer._pending.prims)
                info += f" · {tris:,} triangles"
            self.model_info.setText(info)
        else:
            self.viewer.set_model(None)
            self.viewer.message = ("This one has no GLB to preview (" + ", ".join(e.get("files", [])) +
                                   "). Right-click → Open folder.")
            self.viewer.update()
            self.model_info.setText(e.get("title", ""))
        self.update_source()
        if self.kind() == "animate":
            self.fill_anims()

    def on_clips(self, names):
        self.clip.blockSignals(True)
        self.clip.clear()
        self.clip.addItems(names)
        self.clip.blockSignals(False)
        self.clip.setVisible(bool(names))
        self.play.setVisible(bool(names))
        self.play.setText("Pause")
        self.viewer.playing = True

    def toggle_play(self):
        on = not self.viewer.playing
        self.viewer.set_playing(on)
        self.play.setText("Pause" if on else "Play")

    def library_menu(self, pos):
        it = self.library_list.itemAt(pos)
        if it is None:
            return
        self.library_list.setCurrentItem(it)
        e = it.data(Qt.UserRole)
        m = QMenu(self)
        for key, label in (("retexture", "Retexture…"), ("remesh", "Remesh / convert…"), ("rig", "Rig…")):
            m.addAction(label, lambda k=key: self.mode.setCurrentIndex([x for x, _ in self.MODES].index(k)))
        if e.get("kind") == "rig":
            m.addAction("Animate…", lambda: self.mode.setCurrentIndex(6))
            m.addAction("Text → motion…", lambda: self.mode.setCurrentIndex(7))
        m.addSeparator()
        m.addAction("Save a copy as…", lambda: self.export(e))
        m.addAction("Open folder", lambda: QDesktopServices.openUrl(QUrl.fromLocalFile(e["dir"])))
        m.addAction("Rename…", lambda: self.rename(e))
        self.win.add_phone_menu(m, lambda: [str(Path(e["dir"]) / f) for f in e.get("files", [])
                                            if not f.startswith("texture_") and f != "thumbnail.png"])
        m.addSeparator()
        m.addAction("Delete from library", lambda: self.delete(e))
        m.exec(self.library_list.mapToGlobal(pos))

    def export(self, e):
        files = [f for f in e.get("files", []) if not f.startswith("texture_") and f != "thumbnail.png"]
        if not files:
            return
        first = "model.glb" if "model.glb" in files else files[0]
        filt = ";;".join(f"{f.rsplit('.', 1)[-1].upper()} (*.{f.rsplit('.', 1)[-1]})" for f in files)
        fn, chosen = QFileDialog.getSaveFileName(self, "Save model", str(Path.home() / f"{safe_name(e['title'])}.{first.rsplit('.', 1)[-1]}"), filt)
        if not fn:
            return
        ext = Path(fn).suffix.lstrip(".").lower() or first.rsplit(".", 1)[-1]
        src = next((f for f in files if f.endswith("." + ext)), first)
        shutil.copy2(Path(e["dir"]) / src, fn)
        if ext == "obj" and "model.mtl" in e.get("files", []):
            shutil.copy2(Path(e["dir"]) / "model.mtl", Path(fn).with_suffix(".mtl"))
        self.win.flash(f"Saved {Path(fn).name}.")

    def rename(self, e):
        from PySide6.QtWidgets import QInputDialog
        name, ok = QInputDialog.getText(self, "Rename", "Name", text=e.get("title", ""))
        if ok and name.strip():
            ModelLibrary.update(e, title=name.strip())
            self.reload_library(select=e["dir"])

    def delete(self, e):
        if QMessageBox.question(self, "Delete model", f"Delete “{e.get('title')}” and its files from your library?") \
                != QMessageBox.Yes:
            return
        try:
            ModelLibrary.remove(e)
        except OSError as err:
            self.win.error("Delete", str(err))
        self.current = None
        self.reload_library()

    def import_model(self):
        fn, _ = QFileDialog.getOpenFileName(self, "Open a 3D model", str(Path.home()), "glTF models (*.glb *.gltf)")
        if not fn:
            return
        data = Path(fn).read_bytes()
        try:
            GltfScene(data)
        except Exception as e:  # noqa: BLE001
            self.win.error("Open model", f"Couldn't read that model: {e}")
            return
        entry = self.library().save("imported", {}, Path(fn).stem, {"model.glb": data}, {"expires": 0})
        self.reload_library(select=entry["dir"])

    def open_folder(self):
        d = self.models_dir()
        d.mkdir(parents=True, exist_ok=True)
        QDesktopServices.openUrl(QUrl.fromLocalFile(str(d)))


def row_visible(widget, on: bool):
    """Show/hide a QFormLayout row (field and its label)."""
    widget.setVisible(on)
    p = widget.parentWidget()
    lay = p.layout() if p else None
    if isinstance(lay, QFormLayout):
        lab = lay.labelForField(widget)
        if lab:
            lab.setVisible(on)


class MainWindow(QMainWindow):
    def __init__(self, cfg: Config):
        super().__init__()
        self.cfg = cfg
        self.account_data: dict = {}
        self._workers: list[QThread] = []
        self.setWindowTitle(f"{APP_NAME} {VERSION}")
        self.setWindowIcon(app_icon())
        self._busy: set = set()
        self.resize(*cfg.get("window_size", [1280, 820]))

        self.tabs = QTabWidget()
        self.image_tab = ImageTab(self)
        self.story_tab = StoryTab(self)
        self.chat_tab = ChatTab(self)
        self.stitch_tab = StitchTab(self)
        self.threed_tab = ThreeDTab(self)
        self.tabs.addTab(self.image_tab, "")
        self.tabs.addTab(self.story_tab, "")
        self.tabs.addTab(self.chat_tab, "")
        self.tabs.addTab(self.stitch_tab, "")
        self.tabs.addTab(self.threed_tab, "")
        self.tabs.setCurrentIndex(cfg.get("tab", 0))
        self.setCentralWidget(self.tabs)
        self.tabs.currentChanged.connect(
            lambda _i: [c.hide() for c in self.findChildren(TagCompleter)])
        self.tabs.currentChanged.connect(lambda _i: self.update_account_label())
        for i, key in enumerate(("F1", "F2", "F3", "F4", "F5")):
            QShortcut(QKeySequence(key), self, activated=lambda i=i: self.tabs.setCurrentIndex(i))

        # status bar: our own label (so the blinking cursor can sit right after the text)
        self.status_prefix = QLabel("")
        self.status_label = QLabel("")
        self.status_cursor = TerminalCursor()
        sb = self.statusBar()
        sb.setSizeGripEnabled(True)
        self.goose = GooseLabel(22)
        self._goose_timer = QTimer(self, singleShot=True, timeout=self._goose_settle)
        sb.addWidget(self.goose)
        sb.addWidget(self.status_prefix)
        sb.addWidget(self.status_label)
        sb.addWidget(self.status_cursor, 1)
        self.account = QLabel("")
        sb.addPermanentWidget(self.account)
        self.version_label = QLabel(f"v{VERSION}")
        self.version_label.setObjectName("dim")
        self.version_label.setToolTip("Help → What's new / Check for updates")
        sb.addPermanentWidget(self.version_label)
        self._status_text = ""
        self._flash_timer = QTimer(self, singleShot=True, interval=5000,
                                   timeout=lambda: self._show_status(self._status_text))

        self.scanlines = ScanlineOverlay(self, exclude_fn=self._viewer_rect)
        self.on_theme_changed()

        menu = self.menuBar()
        fm = menu.addMenu("&File")
        a = QAction("&Settings…", self, shortcut=QKeySequence("Ctrl+,"), triggered=self.open_settings)
        fm.addAction(a)
        fm.addAction(QAction("&Refresh account info", self, triggered=lambda: self.refresh_account()))
        fm.addSeparator()
        fm.addAction(QAction("Add to &application menu", self, triggered=self.install_menu_entry))
        fm.addSeparator()
        fm.addAction(QAction("&Quit", self, shortcut=QKeySequence("Ctrl+Q"), triggered=self.close))
        hm = menu.addMenu("&Help")
        hm.addAction(QAction("Check for &updates", self, triggered=lambda: self.updates.check(manual=True)))
        hm.addAction(QAction("&Install update from file…", self, triggered=lambda: self.updates.install_from_file()))
        hm.addAction(QAction("&What's new", self, triggered=lambda: self.updates.whats_new(since=None)))
        hm.addSeparator()
        hm.addAction(QAction("&About", self, triggered=self.about))
        self.updates = Updater(self)

        self.status("Ready.")
        if T["retro"] and cfg.get("boot_anim", True) and os.environ.get("QT_QPA_PLATFORM") != "offscreen":
            self.boot = BootScreen(self, on_done=self._after_boot)
        else:
            self._after_boot()

    def _after_boot(self):
        QTimer.singleShot(1200, self.updates.startup)
        QTimer.singleShot(400, lambda: self.image_tab.refresh_local(quiet=True))
        if self.cfg.get("meshy_key"):
            QTimer.singleShot(700, lambda: self.threed_tab.refresh_balance(quiet=True))
        if self.cfg.get("token"):
            QTimer.singleShot(200, lambda: self.refresh_account(quiet=True))
        else:
            QTimer.singleShot(300, self.open_settings)

    def _viewer_rect(self):
        if self.cfg.get("scanlines_on_images", False):
            return None
        for tab in (self.image_tab, self.stitch_tab):
            if tab.isVisible():
                v = tab.view
                return v.rect().translated(v.mapTo(self, v.rect().topLeft()))
        return None

    def on_theme_changed(self):
        retro = T["retro"]
        st = T.get("style")
        names = (["[F1] IMAGES", "[F2] STORY", "[F3] CHAT", "[F4] STITCH", "[F5] 3D"] if retro
                 else ["★ IMAGES", "★ STORY", "★ CHAT", "★ STITCH", "★ 3D"] if st == "soviet"
                 else [fullwidth(x) for x in ("IMAGES", "STORY", "CHAT", "STITCH", "3D")] if st == "vapor"
                 else ["images", "story", "chat", "stitch", "3d"] if st == "metro"
                 else ["🎨  Images", "📖  Story", "💬  Chat", "🧵  Stitch", "🧊  3D"])
        for i, n in enumerate(names):
            self.tabs.setTabText(i, n)
        for lab in self.findChildren(QLabel):
            base = lab.property("baseText")
            if base:
                lab.setText(heading_text(base))
        for gb in self.findChildren(QGroupBox):
            if gb.property("baseTitle") is None:
                gb.setProperty("baseTitle", gb.title())
            base = gb.property("baseTitle")
            gb.setTitle(group_title(base))
        for ed in self.findChildren(QPlainTextEdit):
            ed.setCursorWidth(8 if retro else 1)
        it = self.image_tab
        it.history.setStyleSheet(strip_style())
        it.batch_strip.setStyleSheet(strip_style())
        it.view.restyle()
        self.stitch_tab.view.restyle()
        self.story_tab.start_page.restyle()
        self.story_tab.start_page.shuffle()
        self.goose.render_state()
        for batch in it.batches.values():
            if batch.get("item") is not None and batch.get("thumb") is not None:
                batch["item"].setIcon(badge_icon(batch["thumb"], len(batch["images"]), 84))
        self.status_prefix.setText("C:\\NOVELAI>" if retro else "")
        self.status_prefix.setVisible(retro)
        self.status_cursor.setVisible(retro)
        self.scanlines.setVisible(retro and self.cfg.get("scanlines", True))
        self.scanlines.setGeometry(self.rect())
        self.scanlines.raise_()
        self.chat_tab.render()
        self._show_status(self._status_text if hasattr(self, "_status_text") else "")

    # ---- helpers
    def ai_colour(self) -> QColor:
        return qc("ai")

    def _show_status(self, msg):
        self.status_label.setText(msg.upper() if T["retro"] else msg)

    def status(self, msg):
        self._status_text = msg
        self._flash_timer.stop()
        self._show_status(msg)

    def flash(self, msg):
        self._show_status(msg)
        self._flash_timer.start()

    def current_status(self) -> str:
        return self.status_label.text()

    # ---- KDE Connect
    def add_phone_menu(self, m: QMenu, files_fn, batch_files=None):
        """'Send to phone' entries: one per reachable KDE Connect device."""
        if not kdeconnect_cli():
            act = m.addAction("Send to phone (needs KDE Connect)")
            act.setEnabled(False)
            return
        try:
            devs = kdeconnect_devices()
        except ApiError as e:
            act = m.addAction("Send to phone — KDE Connect not answering")
            act.setToolTip(str(e))
            act.setEnabled(False)
            return
        if not devs:
            act = m.addAction("Send to phone — no device connected")
            act.setEnabled(False)
            return
        for did, name in devs:
            m.addAction(f"Send to {name} (KDE Connect)", lambda d=did, n=name: self.send_to_phone(d, n, files_fn()))
            if batch_files:
                m.addAction(f"Send whole batch to {name}", lambda d=did, n=name: self.send_to_phone(d, n, batch_files()))

    def send_to_phone(self, device_id, name, paths):
        if not paths:
            return
        self.status(f"Sending {len(paths)} image(s) to {name}…")
        w = CallWorker(kdeconnect_send, device_id, paths)
        self._kde_worker = w
        w.result.connect(lambda _r: self.flash(f"Sent {len(paths)} image(s) to {name}."))
        w.failed.connect(lambda m: self.error("KDE Connect", m))
        w.start()

    # ---- the goose
    def busy(self, key: str, on: bool):
        """Mark a job (generation, upload, download…) as running or finished."""
        (self._busy.add if on else self._busy.discard)(key)
        if on:
            self._goose_timer.stop()
        self._goose_settle()

    def mascot(self, state: str, hold: float = 6.0):
        """Show 'done' or 'error' for a few seconds, then go back to working/idle."""
        self.goose.set_state(state)
        self._goose_timer.start(int(hold * 1000))

    def _goose_settle(self):
        if self._goose_timer.isActive():
            return
        self.goose.set_state(("peck" if "image_wait" in self._busy else "work") if self._busy else "idle")

    def error(self, title, msg):
        self.status("Error — see message.")
        self.mascot("error", 10)
        box = QMessageBox(self)
        box.setWindowTitle(title)
        box.setText(msg)
        box.setIconPixmap(goose_pixmap("error", 88, bg=T["bg"], dpr=self.devicePixelRatioF()))
        box.exec()

    def require_token(self) -> str | None:
        tok = self.cfg.get("token", "").strip()
        if not tok:
            self.open_settings()
            tok = self.cfg.get("token", "").strip()
        return tok or None

    def _run(self, fn, *args, on_ok=None, on_err=None):
        w = CallWorker(fn, *args)
        if on_ok:
            w.result.connect(on_ok)
        if on_err:
            w.failed.connect(on_err)
        w.finished.connect(lambda: self._workers.remove(w) if w in self._workers else None)
        self._workers.append(w)
        w.start()

    # ---- account / models
    def refresh_account(self, quiet=False, then=None):
        tok = self.cfg.get("token", "").strip()
        if not tok:
            return

        def ok(info):
            self.account_data = info
            self._anlas_text = f"{TIERS.get(info['tier'], info['tier'])} · {info['anlas']:,} Anlas  "
            self.update_account_label()
            self.image_tab.update_cost()
            if then:
                then(info)

        def err(m):
            self._anlas_text = "Account: offline  "
            self.update_account_label()
            if not quiet:
                self.error("Couldn't load account info", m)
        self._run(account_info, tok, on_ok=ok, on_err=err)

    def update_account_label(self):
        """Status bar, bottom right: Anlas everywhere, Meshy credits on the 3D tab."""
        if getattr(self, "threed_tab", None) is not None and self.tabs.currentWidget() is self.threed_tab:
            c = getattr(self, "meshy_credits", None)
            self.account.setText(f"Meshy · {c:,} credits  " if c is not None else
                                 "Meshy · no key  " if not self.cfg.get("meshy_key") else "Meshy · credits: ?  ")
        else:
            self.account.setText(getattr(self, "_anlas_text", ""))

    def refresh_text_models(self):
        tok = self.require_token()
        if not tok:
            return
        self.status("Loading text models…")

        def ok(models):
            self.cfg.set("text_models", models)
            self.cfg.save()
            for cb in (self.story_tab.model, self.chat_tab.model):
                cur = cb.currentText()
                cb.clear()
                cb.addItems(models)
                cb.setCurrentText(cur if cur in models else models[0])
            self.flash(f"Loaded {len(models)} text model(s): {', '.join(models)}")
        self._run(list_text_models, tok, on_ok=ok,
                  on_err=lambda m: self.error("Couldn't load text models", m))

    # ---- dialogs
    def open_settings(self, focus_deviantart=False, page=""):
        dlg = SettingsDialog(self, focus_deviantart=focus_deviantart, page=page)
        if dlg.exec():
            self.refresh_account(quiet=True)
            self.chat_tab.render()

    def about(self):
        where = current_exe() if is_frozen() else Path(__file__).resolve()
        box = QMessageBox(self)
        box.setWindowTitle(f"About {APP_NAME}")
        box.setTextFormat(Qt.RichText)
        box.setIconPixmap(svg_pixmap(unit_svg(), 96, self.devicePixelRatioF()))
        box.setText(f"<b>{APP_NAME}</b> v{VERSION}<br>Running from: <code>{html.escape(str(where))}</code><br><br>"
                    "An unofficial desktop client for NovelAI image and text generation "
                    "(formerly “NovelAI Desktop”).<br>Not affiliated with Anlatan/NovelAI.<br>"
                    "Mascot: GOOSE.SYS.<br><br>"
                    f"Settings file: <code>{self.cfg.path}</code>")
        box.exec()

    def install_menu_entry(self):
        try:
            where = install_desktop_entry()
            QMessageBox.information(self, "Added", f"{APP_NAME} is now in your application menu.\n\n{where}")
        except Exception as e:  # noqa: BLE001
            self.error("Couldn't add menu entry", str(e))

    def resizeEvent(self, e):
        super().resizeEvent(e)
        self.scanlines.setGeometry(self.rect())
        self.scanlines.raise_()
        if getattr(self, "boot", None) is not None and self.boot.isVisible():
            self.boot.setGeometry(self.rect())

    def closeEvent(self, e):
        for tab in (self.image_tab, self.story_tab, self.chat_tab, self.stitch_tab):
            tab.store_settings()
        self.cfg.set("window_size", [self.width(), self.height()])
        self.cfg.set("tab", self.tabs.currentIndex())
        try:
            self.cfg.save()
        except OSError:
            pass
        for w in (self.image_tab.worker, self.story_tab.worker, self.chat_tab.worker):
            if w and w.isRunning():
                w.cancelled = True
        for w in [*self._workers, self.image_tab.worker, self.story_tab.worker, self.chat_tab.worker]:
            if w and w.isRunning():
                w.wait(1500)
        super().closeEvent(e)


# ----------------------------------------------------------------------------
# Theme / install
# ----------------------------------------------------------------------------

def theme_key(cfg) -> str:
    key = cfg.get("theme")
    if key in THEMES:
        return key
    return "light" if cfg.get("dark") is False else "green"


def apply_theme(app: QApplication, key: str):
    global T
    T = dict(THEMES.get(key, THEMES["green"]), key=key)
    load_fonts()
    app.setStyle(RetroStyle("Fusion"))
    if key == "light":
        p = app.style().standardPalette()
        p.setColor(QPalette.Highlight, qc("accent"))
        p.setColor(QPalette.Mid, qc("dim"))
        app.setPalette(p)
        app.setStyleSheet(modern_qss())
        return
    p = QPalette()
    text = qc("text")
    p.setColor(QPalette.Window, qc("bg"))
    p.setColor(QPalette.WindowText, text)
    p.setColor(QPalette.Base, qc("field"))
    p.setColor(QPalette.AlternateBase, qc("panel"))
    p.setColor(QPalette.ToolTipBase, qc("panel"))
    p.setColor(QPalette.ToolTipText, text)
    p.setColor(QPalette.Text, text)
    p.setColor(QPalette.Button, qc("panel"))
    p.setColor(QPalette.ButtonText, text)
    p.setColor(QPalette.BrightText, qc("bad"))
    p.setColor(QPalette.Highlight, text if T["retro"] else qc("accent"))
    p.setColor(QPalette.HighlightedText, qc("bg") if T["retro"] else QColor("#ffffff"))
    p.setColor(QPalette.Link, qc("bright"))
    p.setColor(QPalette.Mid, qc("dim"))
    p.setColor(QPalette.PlaceholderText, qc("dim"))
    for role in (QPalette.Text, QPalette.ButtonText, QPalette.WindowText):
        p.setColor(QPalette.Disabled, role, qc("dim"))
    app.setPalette(p)
    app.setStyleSheet(retro_qss() if T["retro"] else modern_qss() + themed_qss())


def _data_home() -> Path:
    return Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local" / "share")


def install_desktop_entry() -> str:
    """Copies the app into ~/.local/share and registers a .desktop launcher + icon."""
    data = _data_home()
    app_dir = data / APP_ID
    app_dir.mkdir(parents=True, exist_ok=True)
    if getattr(sys, "frozen", False):
        target = install_binary(current_exe())
        return f"Installed {APP_NAME} {VERSION} to {target}"
    else:
        src = Path(__file__).resolve()
        target = app_dir / "geraet.py"
        if src != target:
            shutil.copy2(src, target)
        exec_line = f'"{sys.executable}" "{target}"'
    desktop = write_desktop_entry(exec_line)
    return f"Installed {APP_NAME} {VERSION} to {target}\nLauncher: {desktop}"


def write_desktop_entry(exec_line: str) -> Path:
    data = _data_home()
    for sz in (16, 24, 32, 48, 64, 128, 256):
        icon_dir = data / "icons" / "hicolor" / f"{sz}x{sz}" / "apps"
        icon_dir.mkdir(parents=True, exist_ok=True)
        make_icon_pixmap(sz).save(str(icon_dir / f"{APP_ID}.png"), "PNG")
    sc = data / "icons" / "hicolor" / "scalable" / "apps"
    sc.mkdir(parents=True, exist_ok=True)
    (sc / f"{APP_ID}.svg").write_text(unit_svg(), "utf-8")
    os.system(f'gtk-update-icon-cache -f -t "{data / "icons" / "hicolor"}" >/dev/null 2>&1')
    apps = data / "applications"
    apps.mkdir(parents=True, exist_ok=True)
    desktop = apps / f"{APP_ID}.desktop"
    desktop.write_text(
        "[Desktop Entry]\n"
        "Type=Application\n"
        f"Name={APP_NAME}\n"
        "GenericName=NovelAI client\n"
        "Comment=Images, stories and chat with your NovelAI account\n"
        f"Exec={exec_line}\n"
        f"Icon={APP_ID}\n"
        "Terminal=false\n"
        "Categories=Graphics;Office;\n"
        f"StartupWMClass={APP_ID}\n"
        "Keywords=NovelAI;Geraet;Gerat;AI;image;story;anime;\n", "utf-8")
    desktop.chmod(0o755)
    os.system(f'update-desktop-database "{apps}" >/dev/null 2>&1')
    return desktop


def uninstall_desktop_entry() -> str:
    data = _data_home()
    removed = []
    icons = [data / "icons" / "hicolor" / f"{z}x{z}" / "apps" / f"{APP_ID}.png" for z in (16, 24, 32, 48, 64, 128, 256)]
    icons.append(data / "icons" / "hicolor" / "scalable" / "apps" / f"{APP_ID}.svg")
    for p in [data / "applications" / f"{APP_ID}.desktop", *icons]:
        if p.exists():
            p.unlink()
            removed.append(str(p))
    if (data / APP_ID).exists():
        shutil.rmtree(data / APP_ID)
        removed.append(str(data / APP_ID))
    if (data / LEGACY_ID).exists() or (data / "applications" / f"{LEGACY_ID}.desktop").exists():
        remove_legacy_install()
        removed.append(f"old NovelAI Desktop install ({data / LEGACY_ID})")
    return "Removed:\n  " + "\n  ".join(removed) if removed else "Nothing to remove."


# ----------------------------------------------------------------------------
# Updater
# ----------------------------------------------------------------------------

GITHUB_API = os.environ.get("NAI_GITHUB_API", "https://api.github.com").rstrip("/")
ASSET_NAME = BIN_NAME


def parse_version(text: str) -> tuple:
    import re
    m = re.search(r"(\d+)\.(\d+)(?:\.(\d+))?", text or "")
    return tuple(int(x or 0) for x in m.groups()) if m else (0, 0, 0)


def is_frozen() -> bool:
    return bool(getattr(sys, "frozen", False))


def current_exe() -> Path:
    return Path(sys.executable).resolve()


def installed_path() -> Path:
    return _data_home() / APP_ID / BIN_NAME


def legacy_installed_path() -> Path:
    return _data_home() / LEGACY_ID / LEGACY_BIN


def remove_legacy_install():
    """Tidies away the pre-rename NovelAI Desktop launcher, icon and app folder."""
    data = _data_home()
    for p in (data / "applications" / f"{LEGACY_ID}.desktop",
              data / "icons" / "hicolor" / "256x256" / "apps" / f"{LEGACY_ID}.png"):
        try:
            p.unlink(missing_ok=True)
        except OSError:
            pass
    shutil.rmtree(data / LEGACY_ID, ignore_errors=True)
    os.system(f'update-desktop-database "{data / "applications"}" >/dev/null 2>&1')


def child_env() -> dict:
    """Environment for launching another copy of the app: undo what PyInstaller's
    bootloader set up for *this* copy so the new one unpacks itself independently."""
    env = os.environ.copy()
    env["PYINSTALLER_RESET_ENVIRONMENT"] = "1"
    orig = env.pop("LD_LIBRARY_PATH_ORIG", None)
    if orig is not None:
        env["LD_LIBRARY_PATH"] = orig
    elif is_frozen():
        env.pop("LD_LIBRARY_PATH", None)
    for k in ("_MEIPASS2", "_PYI_APPLICATION_HOME_DIR", "_PYI_ARCHIVE_FILE", "_PYI_PARENT_PROCESS_LEVEL",
              "_PYI_SPLASH_IPC"):
        env.pop(k, None)
    return env


def probe_version(path: Path, timeout=90) -> str | None:
    """Asks an app file for its version (makes it executable first). Understands both
    Gerät and pre-rename NovelAI Desktop builds."""
    import subprocess
    try:
        with open(path, "rb") as fh:
            if fh.read(4) != b"\x7fELF":
                return None
        path.chmod(path.stat().st_mode | 0o100)
        out = subprocess.run([str(path), "--version"], env=child_env(), capture_output=True,
                             text=True, timeout=timeout, stdin=subprocess.DEVNULL)
    except (OSError, ValueError, subprocess.SubprocessError):
        return None
    if out.returncode != 0:
        return None
    for line in (out.stdout or "").strip().splitlines():
        for name in (APP_NAME, LEGACY_NAME):
            if line.startswith(name + " "):
                return line[len(name):].strip()
    return None


def downloads_dir() -> Path:
    d = QStandardPaths.writableLocation(QStandardPaths.DownloadLocation)
    return Path(d) if d else Path.home() / "Downloads"


def find_download_updates(cfg) -> list[tuple[str, str]]:
    """Newer app files in ~/Downloads, newest first: [(version, path)].
    Results are cached per file (path+size+mtime) so start-up stays quick."""
    d = downloads_dir()
    cache = dict(cfg.get("probe_cache", {}))
    found = []
    try:
        candidates = [p for p in d.iterdir() if p.is_file()
                      and p.name.startswith(("Geraet", "Gerät", "Gerat", LEGACY_BIN))
                      and not p.name.endswith((".part", ".crdownload", ".tmp", ".download", ".py"))]
    except OSError:
        return []
    for p in candidates:
        try:
            st = p.stat()
        except OSError:
            continue
        key = str(p)
        sig = [st.st_size, int(st.st_mtime)]
        if key in cache and cache[key][:2] == sig:
            ver = cache[key][2]
        else:
            ver = probe_version(p)
            cache[key] = sig + [ver]
        if ver and parse_version(ver) > parse_version(VERSION):
            found.append((ver, key))
    # forget files that are gone
    cfg.set("probe_cache", {k: v for k, v in cache.items() if Path(k).exists()})
    found.sort(key=lambda t: parse_version(t[0]), reverse=True)
    return found


def install_binary(src: Path) -> Path:
    """Atomically puts `src` in place as the installed app (safe even while it's running)
    and refreshes the menu entry."""
    target = installed_path()
    target.parent.mkdir(parents=True, exist_ok=True)
    same_file = target.exists() and src.resolve() == target.resolve()
    if not same_file:
        tmp = target.with_name(target.name + ".new")
        shutil.copyfile(src, tmp)
        tmp.chmod(0o755)
        os.replace(tmp, target)
    target.chmod(0o755)
    write_desktop_entry(f'"{target}"')
    return target


def restart_into(path: Path):
    import subprocess
    subprocess.Popen([str(path)], env=child_env(), start_new_session=True,
                     stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    QApplication.instance().quit()


class _StripAuthOnRedirect(urllib.request.HTTPRedirectHandler):
    """GitHub sends private-release downloads on to a signed storage URL. That host
    must NOT receive our GitHub token (it would also reject the request)."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None and urllib.parse.urlparse(newurl).netloc != urllib.parse.urlparse(req.full_url).netloc:
            for h in ("Authorization", "authorization"):
                new.headers.pop(h, None)
                new.unredirected_hdrs.pop(h, None)
        return new


def _gh_open(url: str, token: str = "", accept: str = "application/vnd.github+json", timeout=30):
    headers = {"User-Agent": USER_AGENT, "Accept": accept, "X-GitHub-Api-Version": "2022-11-28"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    handlers = [_StripAuthOnRedirect()]
    if url.startswith("https"):
        handlers.append(urllib.request.HTTPSHandler(context=ssl_context()))
    return urllib.request.build_opener(*handlers).open(req, timeout=timeout)


def github_latest(repo: str, token: str = "") -> dict | None:
    """Latest release with a 'Geraet' asset. Works for private repos when given a
    read-only token (fine-grained, Contents: Read on that one repo)."""
    repo = repo.strip().strip("/")
    if repo.startswith("https://github.com/"):
        repo = repo[len("https://github.com/"):]
    if repo.count("/") != 1:
        raise ApiError("GitHub repo should look like owner/name.")
    try:
        with _gh_open(f"{GITHUB_API}/repos/{repo}/releases/latest", token, timeout=20) as r:
            rel = json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            raise ApiError(f"No published release found for {repo}"
                           + (" (it's private — add a token in Settings → General)." if not token else
                              " — or the token can't see that repo.")) from None
        if e.code == 401:
            raise ApiError("GitHub rejected the token (expired or mistyped?). Update it in Settings.") from None
        raise ApiError(f"GitHub: HTTP {e.code}") from None
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise ApiError(f"Couldn't check GitHub: {e}") from None
    # Use the API asset URLs: they work for private repos (with the token) and public ones alike.
    assets = {a.get("name"): a.get("url") or a.get("browser_download_url") for a in rel.get("assets", [])}
    name = ASSET_NAME if ASSET_NAME in assets else LEGACY_BIN if LEGACY_BIN in assets else None
    if not name:
        return None
    return {"version": rel.get("tag_name", "").lstrip("v"), "url": assets[name],
            "sha256_url": assets.get(name + ".sha256"), "notes": rel.get("body") or "",
            "page": rel.get("html_url", "")}


def download_file(url: str, dest: Path, progress=None, expected_sha256: str | None = None,
                  token: str = "") -> Path:
    h = hashlib.sha256()
    tmp = dest.with_name(dest.name + ".part")
    try:
        with _gh_open(url, token, accept="application/octet-stream", timeout=120) as r, open(tmp, "wb") as fh:
            total = int(r.headers.get("Content-Length") or 0)
            done = 0
            while True:
                chunk = r.read(1 << 16)
                if not chunk:
                    break
                fh.write(chunk)
                h.update(chunk)
                done += len(chunk)
                if progress:
                    progress(done, total)
    except (urllib.error.URLError, OSError) as e:
        tmp.unlink(missing_ok=True)
        raise ApiError(f"Download failed: {e}") from None
    if expected_sha256 and h.hexdigest().lower() != expected_sha256.lower():
        tmp.unlink(missing_ok=True)
        raise ApiError("The download didn't match its checksum, so it wasn't installed. Try again.")
    os.replace(tmp, dest)
    dest.chmod(0o755)
    return dest


def fetch_text(url: str, token: str = "") -> str:
    with _gh_open(url, token, accept="application/octet-stream", timeout=20) as r:
        return r.read().decode("utf-8", "replace")


def main():
    args = sys.argv[1:]
    if "--help" in args or "-h" in args:
        print(__doc__)
        return 0
    if "--version" in args:
        print(f"{APP_NAME} {VERSION}")
        print(f"{LEGACY_NAME} {VERSION}")   # lets pre-rename (v1.6.x) updaters recognise this build
        return 0
    if "--probe-update" in args:     # diagnostics: what version is that file?
        i = args.index("--probe-update")
        print(probe_version(Path(args[i + 1])) if i + 1 < len(args) else "usage: --probe-update FILE")
        return 0
    QApplication.setApplicationName(APP_NAME)
    QApplication.setDesktopFileName(APP_ID)
    app = QApplication(sys.argv[:1])
    if "--install" in args:
        print(install_desktop_entry())
        print(f"Look for '{APP_NAME}' in your app menu (you may need to log out/in on some desktops).")
        return 0
    if "--uninstall" in args:
        print(uninstall_desktop_entry())
        print(f"Your settings are kept in {config_dir()} — delete that folder to remove them too.")
        return 0
    cfg = Config()
    apply_theme(app, theme_key(cfg))
    win = MainWindow(cfg)
    win.show()
    return app.exec()


if __name__ == "__main__":
    sys.exit(main())
