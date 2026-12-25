# Robo Bunny — Floating Android AI Pet 🐰

Ye ek native Kotlin Android **Floating Overlay** app hai jo aapke **Android Home Screen** (aur dusre apps) ke upar cute glowing bunny ban kar baitha rehta hai!

## Features
- **Floating Bunny Overlay** — screen par kahin bhi drag karo (edge par snap ho jata hai)
- **Tap karte hi Bunny Hop + "Hi!" + Voice Listen** (native Android `TextToSpeech` + `SpeechRecognizer`)
- **Long-press** karne par Settings screen khul jaati hai
- **Termux Proxy Auto Mode** (`http://127.0.0.1:8000`) — aapke `~/AI-ROBOT/server.py` se `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `GROQ_API_KEY` automatically use karta hai (with auto-fallback!)
- **Direct API Mode** — agar Termux band rakhna ho to app ke andar hi Gemini / OpenRouter / Groq key daal sakte ho
- **Offline Demo Fallback** — bina key ke bhi cute Hindi/Hinglish jokes, kahani aur greetings deta hai

## APK Kaise Build Karein (Bina Android Studio ke)
1. Is `AI-ROBOT` folder ko apne **GitHub repo** par push karo (private repo chalega — `.env` commit mat karna!).
2. GitHub repo mein **Actions → Build Robo Bunny APK** open karo.
3. Build complete hone par **`RoboBunny-debug-apk`** artifact download karo aur unzip karke `app-debug.apk` phone mein install karo.
4. App kholo:
   - **Grant Floating Overlay Permission** Allow karo
   - **Grant Mic & Notification Permission** Allow karo
   - **Test Voice ("Hi!")** dabao
   - **Start Floating Bunny** dabao aur Home button press karo!

## Termux Proxy ke saath kaise chalayein
Termux mein:
```bash
python3 ~/AI-ROBOT/server.py
```
Phir Robo Bunny app mein **AI Provider = Auto (Termux Proxy + Fallback)** rakho.
