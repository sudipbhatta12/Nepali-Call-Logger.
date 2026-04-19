# Nepali Call Logger

A powerful Android application designed to automatically record, transcribe, translate, and synchronize phone calls. This project integrates advanced AI capabilities with Google Workspace tools to provide a seamless call logging experience, specifically tailored for the Nepali language.

## Core Features

### Automatic Call Recording
The application automatically detects incoming and outgoing calls and records them in high-quality audio format. This eliminates the need for manual recording and ensuring that no critical conversation is missed.

### AI-Powered Transcription
Using Google Gemini 1.5 Flash and 2.5 models, the app transcribes recorded audio directly into Nepali Devanagari script. The AI is specifically prompted to prioritize accuracy in the Nepali language, handling various dialects and speech patterns.

### Language Translation
After transcription, the conversation is automatically translated from Nepali to English. translated transcripts allow for better understanding and documentation for English-speaking users or for archival purposes.

### Intelligent Data Extraction
Beyond simple transcription, the AI analyzes the conversation to extract key information, including:
- Caller Name
- Professional Position or Title
- Physical Address or Location
- Primary Reason for the Call

### Automated Summarization
The application generates a concise two-sentence summary of every call in English. This allows users to quickly understand the context and outcome of multiple calls without listening to the entire recording.

### Google Sheets Synchronization
All processed data—including call metadata, transcripts (Nepali and English), extracted information, and summaries—is automatically synced to a Google Sheet. This is managed via a Google Apps Script backend, providing a centralized and accessible database of all communications.

### Robust Background Processing
Leveraging Android WorkManager, the application ensures that transcription and synchronization tasks are completed even if the app is closed or the device is restarted. It includes intelligent retry mechanisms for handling network instability or API quota limits.

### Professional Multi-Key Support
The system supports multiple Gemini API keys, allowing for seamless rotation and distribution of requests. This ensures high availability and prevents service interruptions due to individual key quota limits.

### Real-time Debugging and Logs
An integrated log management system provides real-time visibility into the AI processing and synchronization status, making it easy to monitor system health and troubleshoot issues.

## Technical Architecture

- **Platform**: Android (Kotlin)
- **Database**: Room Persistence Library
- **Background Tasks**: WorkManager
- **Networking**: OkHttp and Coroutines
- **AI Integration**: Google Generative AI (Gemini)
- **Cloud Storage**: Google Sheets via Google Apps Script

## Getting Started

1. Configure your Gemini API keys in the application settings.
2. Set up your Google Apps Script URL for synchronization.
3. Grant necessary permissions (Microphone, Phone, Call Logs, and Storage).
4. Select the system folder where your device stores call recordings.

The application will then begin processing new calls automatically.
