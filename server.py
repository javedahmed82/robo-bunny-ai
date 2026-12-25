#!/usr/bin/env python3
"""
Robo Dost local server + secure AI API proxy.
- Binds ONLY to 127.0.0.1 (never exposed to LAN/Wi-Fi).
- Reads API keys from Termux environment variables and/or local .env file.
- Never sends API keys to the browser; /api/status returns booleans only.
- Zero external dependencies (uses Python standard library only).
"""

import json
import mimetypes
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent
PORT = int(os.environ.get("ROBO_PORT", "8000"))

DEFAULT_MODELS = {
    "gemini": os.environ.get("ROBO_GEMINI_MODEL", "gemini-helium"),
    "openrouter": os.environ.get("ROBO_OPENROUTER_MODEL", "google/gemini-2.0-flash-exp:free"),
    "groq": os.environ.get("ROBO_GROQ_MODEL", "llama-3.1-8b-instant"),
    "openai": os.environ.get("ROBO_OPENAI_MODEL", "gpt-4o-mini"),
}


def load_dotenv(env_path: Path) -> None:
    if not env_path.is_file():
        return
    try:
        for raw_line in env_path.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            if line.startswith("export "):
                line = line[7:].strip()
            k, v = line.split("=", 1)
            k = k.strip()
            v = v.strip().strip('"').strip("'")
            if k and k not in os.environ and v:
                os.environ[k] = v
    except Exception:
        pass


load_dotenv(ROOT / ".env")


def get_keys() -> dict:
    return {
        "gemini": (os.environ.get("GEMINI_API_KEY") or os.environ.get("GOOGLE_API_KEY") or "").strip(),
        "openrouter": (os.environ.get("OPENROUTER_API_KEY") or "").strip(),
        "groq": (os.environ.get("GROQ_API_KEY") or "").strip(),
        "openai": (os.environ.get("OPENAI_API_KEY") or "").strip(),
    }


def http_post_json(url: str, headers: dict, payload: dict, timeout: int = 25) -> dict:
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            err_json = json.loads(raw)
            msg = err_json.get("error", {}).get("message") if isinstance(err_json.get("error"), dict) else str(err_json.get("error") or raw)
        except Exception:
            msg = raw[:200] or f"HTTP {e.code}"
        raise RuntimeError(f"HTTP {e.code}: {msg}")


def call_provider(provider: str, key: str, model: str, system_prompt: str, messages: list, image: dict | None, custom_url: str = "") -> str:
    if provider == "gemini":
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{urllib.parse.quote(model, safe='')}:generateContent"
        contents = []
        for idx, m in enumerate(messages):
            role = "model" if m.get("role") == "assistant" else "user"
            parts = [{"text": str(m.get("text", ""))}]
            if idx == len(messages) - 1 and role == "user" and image and image.get("base64"):
                parts.append({
                    "inline_data": {
                        "mime_type": image.get("mimeType") or "image/jpeg",
                        "data": image["base64"],
                    }
                })
            contents.append({"role": role, "parts": parts})
        payload = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": contents,
            "generationConfig": {"temperature": 0.75, "maxOutputTokens": 220},
        }
        headers = {
            "Content-Type": "application/json",
            "x-goog-api-key": key,
        }
        data = http_post_json(url, headers, payload)
        cands = data.get("candidates") or []
        if not cands:
            raise RuntimeError("Empty reply from Gemini")
        parts = cands[0].get("content", {}).get("parts") or []
        text = " ".join(p.get("text", "") for p in parts).strip()
        if not text:
            raise RuntimeError("Empty text from Gemini")
        return text

    # OpenAI-compatible (OpenRouter, Groq, OpenAI)
    if provider == "openrouter":
        url = "https://openrouter.ai/api/v1/chat/completions"
        headers = {
            "Content-Type": "application/json",
            "Authorization": f"Bearer {key}",
            "HTTP-Referer": f"http://127.0.0.1:{PORT}",
            "X-Title": "Robo Dost",
        }
    elif provider == "groq":
        url = "https://api.groq.com/openai/v1/chat/completions"
        headers = {
            "Content-Type": "application/json",
            "Authorization": f"Bearer {key}",
        }
    else:
        url = (custom_url or "https://api.openai.com/v1/chat/completions").strip()
        headers = {
            "Content-Type": "application/json",
            "Authorization": f"Bearer {key}",
        }

    chat_messages = [{"role": "system", "content": system_prompt}]
    for idx, m in enumerate(messages):
        role = "assistant" if m.get("role") == "assistant" else "user"
        text = str(m.get("text", ""))
        if idx == len(messages) - 1 and role == "user" and image and image.get("dataUrl") and provider in ("openrouter", "openai"):
            chat_messages.append({
                "role": "user",
                "content": [
                    {"type": "text", "text": text},
                    {"type": "image_url", "image_url": {"url": image["dataUrl"]}},
                ],
            })
        else:
            chat_messages.append({"role": role, "content": text})

    payload = {
        "model": model,
        "messages": chat_messages,
        "temperature": 0.75,
        "max_tokens": 220,
    }
    data = http_post_json(url, headers, payload)
    choices = data.get("choices") or []
    if not choices:
        raise RuntimeError(f"Empty reply from {provider}")
    text = (choices[0].get("message", {}).get("content") or "").strip()
    if not text:
        raise RuntimeError(f"Empty text from {provider}")
    return text


class RoboHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)

    def end_headers(self):
        # Ensure fresh service worker & app updates
        if self.path.startswith("/api/"):
            self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def _send_json(self, code: int, obj: dict):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path == "/api/status":
            keys = get_keys()
            available = {p: bool(v) for p, v in keys.items()}
            self._send_json(200, {
                "ok": True,
                "providers": available,
                "anyKey": any(available.values()),
                "defaults": DEFAULT_MODELS,
            })
            return
        super().do_GET()

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path != "/api/chat":
            self._send_json(404, {"error": "Not found"})
            return

        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length > 2_500_000:
                self._send_json(413, {"error": "Request too large"})
                return
            body = json.loads(self.rfile.read(length).decode("utf-8"))
        except Exception as e:
            self._send_json(400, {"error": f"Invalid JSON: {e}"})
            return

        keys = get_keys()
        req_provider = (body.get("provider") or "auto").strip().lower()
        req_model = (body.get("model") or "").strip()
        system_prompt = (body.get("systemPrompt") or "Reply briefly in friendly Hinglish.").strip()
        messages = body.get("messages") or []
        image = body.get("image") or None
        custom_url = (body.get("customUrl") or "").strip()

        if not messages:
            self._send_json(400, {"error": "No messages provided"})
            return

        # Build provider try order (with auto-fallback when req_provider == 'auto')
        if req_provider == "auto":
            order = ["gemini", "groq", "openrouter", "openai"] if not image else ["gemini", "openrouter", "openai", "groq"]
            order = [p for p in order if keys.get(p)]
        else:
            if not keys.get(req_provider):
                self._send_json(400, {"error": f"No {req_provider.upper()}_API_KEY found in Termux env or .env"})
                return
            order = [req_provider]

        if not order:
            self._send_json(400, {"error": "No API keys configured in Termux env or .env"})
            return

        errors = []
        for p in order:
            model = req_model if (req_provider != "auto" and req_model) else DEFAULT_MODELS[p]
            use_image = image if p in ("gemini", "openrouter", "openai") else None
            try:
                reply = call_provider(p, keys[p], model, system_prompt, messages, use_image, custom_url)
                self._send_json(200, {"reply": reply, "provider": p, "model": model})
                return
            except Exception as e:
                errors.append(f"{p}: {e}")

        self._send_json(502, {"error": " | ".join(errors)})

    def log_message(self, fmt, *args):
        sys.stderr.write(f"[RoboDost] {fmt % args}\n")


if __name__ == "__main__":
    mimetypes.add_type("application/manifest+json", ".json")
    server = ThreadingHTTPServer(("127.0.0.1", PORT), RoboHandler)
    keys = get_keys()
    active = [p for p, v in keys.items() if v]
    print(f"Robo Dost running at http://127.0.0.1:{PORT}/")
    print(f"Detected Termux API keys: {', '.join(active) if active else 'none (demo mode / browser key)'}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopped.")
