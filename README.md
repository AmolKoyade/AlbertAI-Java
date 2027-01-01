# Albert AI (Java / Spring Boot)

Java version of Albert AI with the same UI and functionality as the original Streamlit app.

## Features
- One-time session login (validates username/password; **credentials are not stored**)
  - Username: 3-30 letters/numbers only (no special characters)
  - Password: min 8 chars, at least 1 letter, 1 number, 1 special character
- Chat (Groq `openai/gpt-oss-120b`) with streaming responses
- Web search context (DuckDuckGo) when no document is attached
- Document upload + summarize + Q&A (PDF, DOCX, CSV, XML, JSON, TXT, MD)
- Image upload/vision Q&A (`qwen/qwen3.8-27b`, fallback `qwen/qwen3.6-27b`)
- Image generation (Hugging Face / Stable Horde / Pollinations fallbacks)
- Session-based chat history with sidebar: multiple chats, search, delete, profile, settings
- Voice input (browser Web Speech API mic) + optional read-aloud replies
- Dark responsive UI, installable as a PWA (Android/desktop)

## Requirements
- Java 21+
- Maven (or use included `mvnw.cmd` on Windows)

## Setup (local)
Set your API key in the **same PowerShell window** where you start the app:

```powershell
$env:GROQ_API_KEY="your_groq_api_key_here"
# optional (improves image generation reliability)
$env:HF_TOKEN="your_huggingface_token_here"
```

## Run locally
```powershell
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
.\mvnw.cmd spring-boot:run
```

Open http://localhost:8080 — you will be redirected to `/login.html`.

## Build jar
```powershell
.\mvnw.cmd clean package
java -jar target/albert-ai-java-1.0.0.jar
```

## Deploy on the web (Railway / Render)
Pushing to GitHub only stores the code. To get a public URL, connect the repo to a host:

1. **Railway** (`https://railway.app`) → New Project → Deploy from GitHub repo → select `AlbertAI-java`
2. Add **Environment Variables** in the host dashboard:
   - `GROQ_API_KEY` = your Groq key (required for chat)
   - `HF_TOKEN` = optional
   - Do **not** set `PORT` manually; the host provides it (`server.port=${PORT:8080}`)
3. Generate a Domain (Railway) / open the `onrender.com` URL (Render)

**Render alternative:** Web Service → Java → Build Command `mvn -q -DskipTests clean package` → Start Command `java -jar target/albert-ai-java-1.0.0.jar` → add `GROQ_API_KEY`.

## Notes
- Uploaded files are processed in memory (max 20 MB).
- Images are one-shot (cleared after answer). Documents stay active for follow-up questions.
- Chat history sent to model is capped (last 80 messages / safety char trim).
- Login is for UI access only; it does **not** authenticate with Groq — the server uses `GROQ_API_KEY`.
- **Never commit real API keys.** `application.properties` only reads `${GROQ_API_KEY:}` from the environment.
