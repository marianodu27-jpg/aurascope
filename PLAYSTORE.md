# AuraScope — Guida al Play Store

## Problema critico: Shizuku e Play Store

AuraScope usa **Shizuku API** per concedere/revocare permessi runtime senza root.
Questo ha implicazioni importanti per la pubblicazione sul Play Store.

---

## Opzione A — Pubblicazione normale (consigliata per utenti avanzati)

Il Play Store **permette** app che usano Shizuku, purché:

1. **Non dichiari** `QUERY_ALL_PACKAGES` senza giustificazione (va compilato il modulo Google)
2. **Non usi** API di sistema private (le nostre chiamate `pm grant/revoke` via shell sono OK)
3. **Il description** spieghi chiaramente che richiede Shizuku

### Passi per pubblicare:

1. Crea un account Google Play Console: https://play.google.com/console
   - Costo una-tantum: 25 USD

2. Genera il keystore per firmare l'app:
   ```
   keytool -genkey -v -keystore aurascope.jks -alias aurascope \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
   **Salva il keystore e le password in un posto sicuro — non si recuperano.**

3. Configura la firma in `app/build.gradle` (aggiungi in `android { }`):
   ```groovy
   signingConfigs {
       release {
           storeFile file("aurascope.jks")
           storePassword System.getenv("KEYSTORE_PASS")
           keyAlias "aurascope"
           keyPassword System.getenv("KEY_PASS")
       }
   }
   buildTypes {
       release {
           signingConfig signingConfigs.release
           ...
       }
   }
   ```

4. Genera l'AAB (Android App Bundle):
   ```
   ./gradlew bundleRelease
   ```
   Il file si trova in: `app/build/outputs/bundle/release/app-release.aab`

5. Compila il modulo `QUERY_ALL_PACKAGES` su Play Console (Declaration → Permissions)

6. Prepara le store listing:
   - **Titolo breve:** AuraScope (max 30 char)
   - **Descrizione breve:** Gestione automatica dei permessi basata sul contesto
   - **Categoria:** Tools / Productivity
   - **Screenshot:** obbligatori (min 2 per telefono)
   - **Icona:** 512×512 PNG
   - **Feature graphic:** 1024×500 PNG

7. Imposta il **Content Rating** (IARC questionnaire)

8. Scegli **Accesso anticipato** (Open testing) prima del lancio completo

---

## Opzione B — Distribuzione alternativa (più semplice, senza limitazioni Play Store)

Se il Play Store dovesse rifiutare l'app per via dei permessi di sistema:

- **GitHub Releases**: distribuisci l'APK firmato direttamente su GitHub
- **F-Droid**: repository open source Android — ideale per app che richiedono Shizuku
  - Richiede: codice open source su GitHub/GitLab
  - Guida: https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide
- **IzzyOnDroid**: repository F-Droid compatibile, processo più veloce

**Raccomandazione per AuraScope:** F-Droid + GitHub Release è il percorso più
naturale per un'app che richiede Shizuku, poiché il pubblico target (utenti avanzati)
sa come installare APK da fonti esterne.

---

## Note legali obbligatorie per Play Store

1. **Privacy Policy**: obbligatoria. AuraScope accede a:
   - Activity Recognition (movimento)
   - Calendario
   - Rete WiFi (SSID)
   - Bluetooth (dispositivi connessi)
   - Lista app installate

2. **Target audience**: imposta 18+ dato l'utilizzo di API di sistema privilegiate

3. **App permissions declaration**: dichiara ogni permesso usato e il motivo

---

## Struttura consigliata del Play Store listing (IT)

**Titolo:** AuraScope – Permessi Contestuali

**Descrizione breve:**
Gestisce automaticamente i permessi Android in base a dove sei: auto, casa, riunione.

**Descrizione completa:**
AuraScope è un gestore di permessi contestuale che usa Activity Recognition, WiFi e
Bluetooth per capire dove sei e concedere/revocare automaticamente i permessi runtime
alle app.

⚠️ Richiede Shizuku (gratuito, disponibile su Play Store)

Funzionalità:
• Rilevazione automatica contesto (auto, casa, riunione, passeggiata)
• Gestione permessi via Shizuku (senza root)
• Regole personalizzabili per ogni app e contesto
• Log di tutte le azioni
• Predictor ML con TensorFlow Lite
• Supporta Android 8.0+

Privacy first: AuraScope non invia alcun dato a server esterni.
