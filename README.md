# Voice Keyboard

An Android keyboard with a smart microphone. You speak, Google's free speech recognition writes down what you said, and Claude (Anthropic's AI) cleans it up: punctuation, no "um"s, names spelled right. It can also translate as you speak.

Based on [HeliBoard](https://github.com/HeliBorg/HeliBoard), a privacy-friendly open-source keyboard. The full keyboard is still there: number row, emoji, bigger keys by default.

## What it does

- **Tap 🎙 to talk, tap again to finish.** It keeps listening through pauses.
- **Clean text.** Adds punctuation, removes fillers and false starts, writes numbers as digits, and spells your names right (you set them in a list).
- **Translate while you speak.** Start with "translate into Turkish …" (or "переведи на английский …", "İngilizceye çevir …") and the rest comes out translated.
- **Output language.** Long-press 🎙 to choose: same as spoken, English, Türkçe, Русский, Українська or Español.
- **✨ Command mode.** Long-press 🎙 to speak an instruction, for example "write a polite reply saying I'll be late" or "make this shorter" (works on selected text).
- **Tone fits the app.** Casual in chats, polished in email.
- **Safe by default.** The mic is off in password fields. If Claude can't be reached, Google's raw text is typed so nothing is lost.

Languages tested: English, Turkish, Russian, Ukrainian, Spanish.

## You need your own Anthropic API key

This app has **no key built in**. Each user brings their own:

1. Create a key at [console.anthropic.com](https://console.anthropic.com) → API keys, and add a little credit.
2. In the app, open **Voice settings** (long-press 🎙 → Voice settings).
3. Paste the key and tap **Test Claude**. You should see ✅.

The key is stored only on your phone (app private storage) and sent only to Anthropic.

**Cost:** about $0.001 per message with Claude Haiku (default); a $5 credit lasts thousands of messages. Sonnet is optional, for long emails, at about 2× the price. The settings screen shows an estimate of what you've spent; the exact amount is in the Anthropic Console under Usage.

## Privacy

- Speech to text: Google's on-device or online speech recognizer (the one built into Android).
- Only the dictated text goes to Claude. Typed text is never sent.
- Unlike the original HeliBoard, this keyboard needs the **internet** and **microphone** permissions for the voice feature.

## Build

Requirements: JDK 17, Android SDK (platform 37.0) and NDK 28.0.13004108.

```bash
export JAVA_HOME=/path/to/jdk17
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/
```

The voice code is in `app/src/main/java/helium314/keyboard/voice/`:

| File | What it does |
|---|---|
| `VoiceController.kt` | Mic button, Google speech recognition, long-press menu |
| `VoiceClient.kt` | Calls Claude with the official Anthropic Java SDK |
| `Prompts.kt` | The instructions Claude follows for dictation and commands |
| `VoiceSettingsActivity.kt` | Settings screen: key, model, name list, test button |

Note: release and debug builds shrink code with R8. `app/proguard-rules.pro` keeps the Anthropic SDK and Jackson classes; without these rules every Claude call fails with a JSON error.

## Changes from HeliBoard

- New `voice` package (above); mic key opens Claude voice input instead of another voice app.
- Mic and emoji pinned in the toolbar, number row on, keys 15% taller by default.
- Internet and microphone permissions added; app name "Voice Keyboard", package `com.julia.voicekeyboard`.

## License

GPL-3.0, same as HeliBoard (see [LICENSE](LICENSE)). The original HeliBoard README with its credits is in [HELIBOARD-README.md](HELIBOARD-README.md). All credit for the keyboard itself goes to the HeliBoard, OpenBoard and AOSP contributors.

Author of the voice features: Yuliia Koktebel.
