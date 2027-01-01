# ParchaPulse

An Android app that copies a paper prescription slip (parcha) into a medicine list you check yourself, in English or
Nepali. It also lists hospitals and puts Nepal's ambulance line, 102, one tap away.

## Run it

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Put a `debug.keystore` in the project directory (for example, a copy of `~/.android/debug.keystore`). Google sign-in works only if its SHA-1 is registered for this app in the Firebase console.
5. Start the prescription model (see below)
6. Run the **debug** build on a phone connected by USB with USB debugging on

## Prescription model

Prescriptions are read by a fine-tuned Qwen3.5-2B vision model running on your own computer with
[llama.cpp](https://github.com/ggml-org/llama.cpp). No cloud AI service or API key is used. The model files are not in this repository.

```powershell
.\tools\start-model-server.ps1 -ModelDir "C:\path\to\model-folder"
```

Wait for `READY`, then connect the phone. The photo goes over USB to `127.0.0.1:8177` on the computer. Release builds
block this unencrypted connection, so scanning works in debug builds only.

**For demos only.** The model can misread or invent medicines. It often rewords timing wrongly, for
example "1-0-1" as "Once daily". The app rejects blank photos and leaves values blank when they are missing from the model's
own transcription, but this does not catch every mistake, such as a medicine the model skipped. Always check every field against the original slip.
