# AI Question Assistant

A locally-hosted Spring Boot application that automatically captures questions from a phone camera (or microphone), gets AI-generated answers via Google Gemini (or OpenAI), and serves those answers in real-time to another device — all over your local network.

---

## Architecture

```
┌─────────────────────┐ ┌──────────────────────────────────────┐ ┌─────────────────────┐
│ │ POST │ │ GET │ │
│ PHONE (Camera) │──────── │ YOUR PC (Server) │ ────────│ ANOTHER DEVICE │
│ │/question│ │ /answer │ │
│ Opens capture.html │ │ ┌──────────────────────────────┐ │ │ Opens answer.html │
│ in browser │ /question│ │ Gemini AI API │ │ │ Auto-polls every │
│ │ /audio │ │ (Vision + Audio + Text) │ │ │ 5 seconds │
│ Auto-captures OR │ │ └──────────────────────────────┘ │ │ │
│ Records audio │ │ │ │ │
└─────────────────────┘ └──────────────────────────────────────┘ └─────────────────────┘
 │ │ │
 │ Same Wi-Fi Network (192.168.x.x) │
 └────────────────────────────────────────┴────────────────────────────────────────┘
```

### Data Flow — Image Mode

```
1. Phone browser opens https://<PC_IP>:8083/capture.html
2. Camera activates (rear-facing by default)
3. User presses "Start Auto-Capture"
4. Every 20 seconds, a frame is captured from the video feed
5. Change detection compares current frame with previous frame
6. If pixels changed significantly (new question appeared):
 │
 ▼
7. Image is POSTed to /question endpoint as multipart form-data
 │
 ▼
8. Server converts image to base64 → sends to Gemini Vision API
 (Gemini reads the question from the image AND answers it in one call)
 │
 ▼
9. AI response is stored in memory as latest answer
 │
 ▼
10. answer.html on another device polls GET /answer every 5s
 │
 ▼
11. New answer appears automatically — no manual refresh needed
```

### Data Flow — Audio Mode

```
1. Phone browser opens https://<PC_IP>:8083/capture.html
2. User presses " Record Question" and speaks the question
3. User presses " Stop & Send"
4. Audio blob is POSTed to /question/audio as multipart form-data
 │
 ▼
5. Server converts audio to base64 → sends directly to Gemini API
 (Gemini natively understands audio — no extra transcription step)
 │
 ▼
6. AI listens to audio, understands the question, and responds
 │
 ▼
7. Answer is stored in memory → answer.html picks it up via polling
```

### Sync Diagram

```
Phone (capture.html) Server (:8083) Other Device (answer.html)
 │ image or audio │ │
 │── POST /question ───────── │ │
 │── POST /question/audio ─── │ │
 │ │ Gemini Vision/Audio │
 │ │ stores result │
 │ │ ──── GET /answer ────│ (polls every 5s)
 │ │───── JSON ────────── │
 │ │ │ displays new answer
```

---

## Dependencies & Their Roles

| Dependency | Version | Purpose |
|------------|---------|---------|
| **Spring Boot Starter Web** | 3.2.5 | Provides the embedded Tomcat server, REST controller support, multipart file upload handling, and static file serving |
| **Java HttpClient** | (built-in JDK 21) | Makes HTTP requests to Google Gemini API without needing external HTTP libraries |
| **Spring Boot Maven Plugin** | 3.2.5 | Packages the app as an executable JAR and enables `mvn spring-boot:run` |
| **Marked.js** | (CDN) | Client-side markdown rendering for formatted answers (code blocks, bold, lists) |

### How Each Dependency Helps

- **Spring Boot Starter Web**: Handles the entire HTTP layer — listens on port 8083, routes `POST /question`, `POST /question/audio`, and `GET /answer`, parses multipart image/audio uploads, serves `capture.html` and `answer.html` as static resources, and binds to `0.0.0.0` so all network devices can reach it.

- **Java HttpClient**: After the image is base64-encoded (or audio is base64-encoded), the built-in `java.net.http.HttpClient` sends a POST request to Google Gemini's `generateContent` endpoint with inline data and parses the AI's answer from the JSON response.

- **Marked.js**: Renders Gemini's markdown-formatted answers (code blocks, bullet points, bold text) as properly styled HTML on the answer page.

### No Extra Dependencies for Audio or Image

Both image and audio processing require **no additional libraries**:
- Gemini Vision API reads text from images directly — no OCR library needed
- Gemini API natively accepts audio as base64 inline data — no speech-to-text library needed
- The browser's built-in `MediaRecorder` API handles audio recording on the phone side

---

## Evolution: From Tesseract OCR to Gemini Vision

Initially, the project used **Tess4J (Tesseract OCR v5.11.0)** to extract text from images:

```
OLD: Image → Tesseract OCR (extract text) → Send text to Gemini → Answer
NEW: Image → Send directly to Gemini Vision → Reads + Answers in one call
```

### Why we moved away from Tesseract:

| Issue | Impact |
|-------|--------|
| Poor accuracy on phone camera images | Angles, blur, and lighting caused garbage text |
| Failed on complex/long questions | Multi-line or formatted text was unreadable |
| Required system installation | Had to install Tesseract binary + traineddata files |
| Extra dependency | Tess4J JAR added to project size |
| Two-step process | OCR could fail silently, sending garbage to AI |

### Why Gemini Vision is better:

| Benefit | Detail |
|---------|--------|
| Reads any text | Handles blur, angles, handwriting, complex layouts |
| One API call | Reads the question AND answers it simultaneously |
| Zero dependencies | No system installation, no extra JARs |
| Context-aware | Understands what's a question vs. noise in the image |

---

## Project Structure

```
Assistant/
├── pom.xml # Maven config with dependencies
├── README.md # This file
└── src/main/
 ├── java/org/example/
 │ ├── Main.java # Spring Boot entry point
 │ ├── controller/
 │ │ └── AssistantController.java # REST endpoints (image, audio, answer)
 │ └── service/
 │ └── AssistantService.java # Image Vision + Audio + AI logic
 └── resources/
 ├── application.properties # Server config, API key
 ├── keystore.p12 # Self-signed SSL cert (for camera/mic access)
 └── static/
 ├── capture.html # Phone camera + audio capture web app
 └── answer.html # Auto-polling answer display page (markdown)
```

---

## API Endpoints

| Method | Endpoint | Description | Input | Output |
|--------|----------|-------------|-------|--------|
| POST | `/question` | Receives image, sends to Gemini Vision | Multipart form: field `image` (JPEG/PNG) | `{ "status": "processed", "question": "...", "answer": "..." }` |
| POST | `/question/audio` | Receives audio, sends to Gemini directly | Multipart form: field `audio` (webm/mp3) | `{ "status": "processed", "question": "...", "answer": "..." }` |
| GET | `/answer` | Returns latest Q&A pair | None | `{ "status": "ready", "question": "...", "answer": "..." }` |
| GET | `/capture.html` | Phone camera + audio capture UI | None | HTML page |
| GET | `/answer.html` | Auto-polling answer viewer | None | HTML page (polls /answer every 5s) |

---

## Setup & Installation

### Prerequisites

1. **Java 21** installed
2. **Maven** installed
3. **Google Gemini API Key** (free) from https://aistudio.google.com/apikey

That's it — no Tesseract, no system-level installations.

### Configuration

Edit `src/main/resources/application.properties`:

```properties
server.port=8083
server.address=0.0.0.0

# Google Gemini API key (free tier: 15 req/min, 1500/day)
gemini.api.key=YOUR_GEMINI_API_KEY_HERE
```

### Generate SSL Certificate (required for camera/mic on phone)

From the project root directory:

```bash
keytool -genkeypair -alias assistant -keyalg RSA -keysize 2048 -storetype PKCS12 -keystore src/main/resources/keystore.p12 -validity 365 -storepass changeit -dname "CN=localhost"
```

### Run

```bash
mvn spring-boot:run
```

The server starts at `https://0.0.0.0:8083`

### Firewall

**Mac**: System Settings → Network → Firewall → allow incoming connections for Java

**Windows**: Run in admin CMD:
```cmd
netsh advfirewall firewall add rule name="Spring Boot 8083" dir=in action=allow protocol=TCP localport=8083
```

### Find Your Local IP

**Mac**:
```bash
ipconfig getifaddr en0
```

**Windows**:
```cmd
ipconfig
```

Look for `IPv4 Address` under your Wi-Fi adapter (e.g., `192.168.18.178`).

> Use the **local/private IP** (192.168.x.x or 10.x.x.x), NOT your public IP.

---

## Usage

### On Phone (Question Sender)

1. Connect phone to the **same Wi-Fi** as your PC/Mac
2. Open browser and go to `https://<YOUR_LOCAL_IP>:8083/capture.html`
3. Accept the self-signed certificate warning (Advanced → Proceed)
4. **Camera Mode**: Allow camera access → point at screen → press "Start Auto-Capture"
5. **Audio Mode**: Press " Record Question" → speak your question → press " Stop & Send"
6. Both modes send the question to the server and receive an AI answer

### On Another Device (Answer Receiver)

1. Open browser and go to `https://<YOUR_LOCAL_IP>:8083/answer.html`
2. Accept the certificate warning
3. The page **auto-polls every 5 seconds**
4. Answers appear automatically with markdown formatting (code blocks, bold, lists)

---

## How Change Detection Works

The phone web app (`capture.html`) implements a simple pixel-difference algorithm:

1. Every 20 seconds (configurable), it captures the current video frame onto a canvas
2. It samples every 1000th pixel and compares RGB values with the previous frame
3. If the average difference exceeds a threshold (50), it considers the content changed
4. Only then does it send the image to the server
5. A **send lock** prevents new requests while the previous one is still processing

This prevents redundant API calls when the same question is still displayed.

---

## How Auto-Polling Works

The answer page (`answer.html`) uses a simple polling mechanism:

1. Every 5 seconds, it fetches `GET /answer` from the server
2. If the question text has changed from what's currently displayed, it updates the UI
3. Answers are rendered as **formatted markdown** (code blocks, lists, bold, etc.)
4. This creates a near real-time experience without needing WebSockets

---

## How Audio Mode Works

1. User presses "Record" on the phone — browser's `MediaRecorder` API captures audio from the microphone
2. On stop, the audio blob (webm format) is sent to `POST /question/audio`
3. Server converts audio bytes to base64 and sends it to Gemini API with `inline_data`
4. Gemini natively understands audio — it listens, transcribes, and answers in one API call
5. No separate speech-to-text service or dependency is needed

---

## How Image Mode Works

1. Phone captures a frame from the camera feed
2. Image is sent as JPEG to `POST /question`
3. Server converts image to base64 and sends it to Gemini Vision API with `inline_data`
4. Gemini reads the text from the image AND generates an answer — all in one API call
5. No OCR library needed — Gemini handles blurry, angled, handwritten text

---

## AI Provider: Switching Between Gemini and OpenAI

The project supports both **Google Gemini** (free) and **OpenAI** (paid). Gemini is active by default.

### To switch to OpenAI:

1. In `application.properties`:
- Comment out `gemini.api.key=...`
- Uncomment `openai.api.key=...` and add your key

2. In `AssistantService.java`:
- Comment out the Gemini `askAI` method
- Uncomment the OpenAI `askAI` method
- Swap the `@Value` annotations at the top

> Audio and Image vision modes only work with Gemini. For OpenAI, you'd need Whisper API (audio) and GPT-4 Vision (images) with different request formats.

### Cost Comparison

| Provider | Model | Cost |
|----------|-------|------|
| **Google Gemini** | gemini-2.5-flash | **Free** (15 req/min, 1500/day) |
| **OpenAI** | gpt-4o-mini | ~$0.15 / 1M input tokens |

---

## Security Notes

- The server binds to `0.0.0.0` — accessible to all devices on your network
- `@CrossOrigin(origins = "*")` is enabled for ease of use on local network
- Self-signed HTTPS is used for camera/mic browser permissions
- **Do not expose this to the internet** — your API key would be at risk
- For production use, add authentication and restrict CORS origins

---

## Troubleshooting

| Issue | Solution |
|-------|----------|
| Phone can't connect | Check firewall, ensure same Wi-Fi, verify local IP (not public IP) |
| Camera/mic doesn't start | Must use HTTPS — accept the self-signed cert warning first |
| Gemini returns 429 | Rate limit hit — wait 60s, or increase capture interval |
| Gemini returns 503 | Model busy — app retries automatically up to 3 times |
| Answer not formatted | Ensure answer.html loads marked.js from CDN (needs internet) |
| Certificate warning | Expected with self-signed cert — click Advanced → Proceed |
| Image answer wrong | Ensure image is clear and question is fully visible in frame |
| Audio answer empty | Ensure recording is at least 1-2 seconds long, speak clearly |

---

## Rate Limit Protection

The app has 3 layers of protection against hitting Gemini's 15 req/min limit:

1. **Pixel change detection** (capture.html) — only sends if screen content actually changed
2. **Send lock** (capture.html) — blocks new requests while previous is still processing
3. **Retry with backoff** (server) — on 429/503, waits 3s and retries up to 3 times

Default capture interval is **20 seconds** = max 3 req/min, well within limits.