# Albert AI (Java / Spring Boot)

Java version of Albert AI with the same UI and functionality as the original Streamlit app.

## Features
- Chat (Groq `openai/gpt-oss-120b`) with streaming responses
- Web search context (DuckDuckGo) when no document is attached
- Document upload + summarize + Q&A (PDF, DOCX, CSV, XML, JSON, TXT, MD)
- Image upload/vision Q&A (`qwen/qwen3.8-27b`, fallback `qwen/qwen3.6-27b`)
- Image generation (Hugging Face / Stable Horde / Pollinations fallbacks)
- Session-based chat history (no login)
- Same dark responsive UI

## Requirements
- Java 21+
- Maven (or use included `mvnw.cmd`)

## Setup
Set your API key:

```powershell
$env:GROQ_API_KEY="your_groq_api_key_here"
# optional
$env:HF_TOKEN="your_huggingface_token_here"
```

## Run
```powershell
.\mvnw.cmd spring-boot:run
```

Open http://localhost:8080

## Build jar
```powershell
.\mvnw.cmd clean package
java -jar target/albert-ai-java-1.0.0.jar
```

## Notes
- Uploaded files are processed in memory (max 20 MB).
- Images are one-shot (cleared after answer). Documents stay active for follow-up questions.
- Chat history sent to model is capped (last 80 messages / safety char trim).
- Do not commit real API keys.
