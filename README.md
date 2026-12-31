# New Era — Yara AI Assistant

एक आधुनिक, सुरक्षित और हिंदी/Hinglish/English सपोर्ट करने वाला Android AI वॉयस असिस्टेंट, जो **Cloudflare Workers AI** और ऑन-डिवाइस **Hey Yara** wake-word के साथ चलता है।

## मुख्य विशेषताएँ (Features)

### Android App (Kotlin + Jetpack Compose)
- **Aurora Glass UI**: एनिमेटेड `YaraOrb` (idle / listening / thinking स्टेट), आधुनिक डार्क थीम, और साफ रिस्पॉन्स कार्ड्स।
- **Android 15 Edge-to-Edge & Keyboard Fix**: `enableEdgeToEdge()`, `statusBarsPadding()`, `navigationBarsPadding()`, और `imePadding()` ताकि स्टेटस बार या कीबोर्ड से कोई UI न ढके।
- **Response Modes**: `🎯 Accurate` (डिफ़ॉल्ट — कम temperature, स्टेप-बाय-स्टेप जाँच), `⚡ Concise`, `📚 Detailed`, और `✨ Creative`।
- **Verified Clickable Sources**: लाइव न्यूज़ (`GDELT`) और तथ्यात्मक प्रश्नों (`Wikipedia`) के स्रोतों के क्लिक करने योग्य कार्ड्स और `● Live News` / `● Verified` बैज।
- **Rich Markdown Rendering**: **बोल्ड**, *इटैलिक*, `` `inline code` ``, कोड ब्लॉक्स, हेडिंग्स, और बुलेट लिस्ट का नेटिव Compose रेंडरिंग।
- **Smart Voice Experience**:
  - ऑन-डिवाइस **Hey Era / Hey Yara** dual wake-word (`sherpa-onnx`), लॉक-स्क्रीन पर भी खुलने वाला high-priority wake alert, notification से तुरंत stop नियंत्रण, ऐप हेडर में live `ERA ON / ERA OFF` पिल, और Settings में **Test Era** व **Battery** शॉर्टकट।
  - Tap-to-talk में **Auto / हिन्दी (`hi-IN`) / English (`en-IN`)** भाषा चुनाव और लाइव partial transcript।
  - वॉयस सवालों पर **Auto-speak** विकल्प (`TextToSpeech`, markdown साफ़ करके पढ़ता है; जवाब बोलकर खत्म होने के बाद ही wake-word फिर से सुनता है ताकि खुद की आवाज़ से ट्रिगर न हो)।
  - प्रत्येक जवाब पर **Copy**, **Listen/Stop**, और **Share** बटन।
- **Local Persistence & Retry**: चैट हिस्ट्री और यूज़र प्राथमिकताएँ डिवाइस पर सेव रहती हैं (पासवर्ड/API key सेव नहीं होती), `New Chat` और फेल हुए सवाल पर एक-टैप `Retry` बटन।

### Cloudflare Worker Backend (`backend/worker`)
- **Secure Auth & JWK Caching**: Firebase ID token सत्यापन, `Cache-Control` आधारित Google JWK कैशिंग, और per-user rate limiting (`CHAT_LIMITER`)।
- **Higher Accuracy Grounding**:
  - सिस्टम प्रॉम्प्ट में वर्तमान **IST + UTC तारीख व समय**।
  - **GDELT** से पिछले 24 घंटे की ताज़ा खबरों की deduplicated + HTML-decoded खोज (हिंदी, Hinglish, और English क्वेरीज़ के लिए)।
  - तथ्यात्मक सवालों के लिए **Wikipedia REST API** से मुफ़्त fail-open संदर्भ।
- **Provider-Neutral Gateway**: डिफ़ॉल्ट रूप से बिना किसी paid key के **Cloudflare Workers AI** चलता है। वैकल्पिक रूप से सर्वर-साइड `OPENAI_API_KEY` सेट करने पर OpenAI-compatible provider अपने-आप इस्तेमाल होता है और फ़ेल होने पर Workers AI पर fallback करता है।

## प्रोजेक्ट संरचना

```text
app/src/main/java/com/newera/ai/
  ├─ MainActivity.kt      # Activity lifecycle, edge-to-edge, voice & wake orchestration
  ├─ YaraUi.kt            # Aurora UI, YaraOrb, Markdown renderer, source cards, Settings dialog
  ├─ ApiClient.kt         # Firebase sign-in & Worker /v1/chat client
  ├─ Models.kt            # Typed chat models, modes, languages & local persistence
  └─ WakeWordService.kt   # On-device Hey Yara sherpa-onnx foreground service
backend/worker/src/
  ├─ index.ts             # Worker routes, auth, JWK cache, rate limiting
  ├─ knowledge.ts         # GDELT live news & Wikipedia factual grounding
  ├─ providers.ts         # Accuracy modes, prompts & multi-provider gateway
  └─ cloudinary.ts        # Optional Cloudinary configuration helpers
docs/
  └─ JARVIS_INSPIRED_ARCHITECTURE.md
```

## टेस्ट और बिल्ड

### Backend Worker
```bash
cd backend/worker
npm install
npm test
npm run build
```

### Android APK
```bash
gradle --no-daemon :app:assembleDebug
```

> नोट: ऑन-डिवाइस `Hey Yara` wake-word के लिए CI वर्कफ़्लो (`.github/workflows/android.yml` और `.github/workflows/android-release.yml`) `sherpa-onnx` मॉडल डाउनलोड करके `app/src/main/assets/kws/` में तैयार करते हैं।

## सुरक्षा नियम

- किसी भी AI provider API key, पासवर्ड, या keystore को Android APK या Git में कभी commit न करें।
- Firebase Web API Key और Email/Password केवल ऐप के साइन-इन फ़ॉर्म में रनटाइम पर उपयोग होते हैं; पासवर्ड या ID token डिस्क पर सेव नहीं किया जाता।
- बाहरी समाचार और Wikipedia सारांश को हमेशा untrusted डेटा की तरह ट्रीट किया जाता है।

अधिक आर्किटेक्चर विवरण के लिए [docs/JARVIS_INSPIRED_ARCHITECTURE.md](docs/JARVIS_INSPIRED_ARCHITECTURE.md) देखें।
