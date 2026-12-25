# Cloud backup setup (one time, free)

## 1. Supabase
1. https://supabase.com > New project (Free plan).
2. SQL Editor > New query > paste all of `supabase.sql` > Run.
3. From Project Settings, copy the **Project URL** and the **publishable** (or anon) key.

## 2. Google Cloud Console (https://console.cloud.google.com)
1. Create a project.
2. Google Auth Platform (OAuth consent screen): External, fill the app name and your email.
   Under Audience, add your Gmail as a **test user**.
3. Clients > Create client > **Web application**. Copy its **Client ID**.
4. Clients > Create client > **Android**:
   - Package name: `com.gymapp`
   - SHA-1: run `.\gradlew.bat signingReport` and copy the SHA1 of variant `release`.

## 3. Connect them
Supabase > Authentication > Sign In / Providers > Google: enable it and put the **Web** client ID
in "Client IDs". If it insists on a client secret, paste it there only, never into the app.

## 4. Paste the values into `.env`
Open `.env` in the project folder (Git ignores it):
```
SUPABASE_URL=https://xxxx.supabase.co
SUPABASE_KEY=your publishable or anon key
GOOGLE_WEB_CLIENT_ID=xxxx.apps.googleusercontent.com
```

Never use the `service_role` / secret key in the app.

## 5. Install, then tap the round profile button on Home
`.\gradlew.bat installRelease --console=plain`

---

# Satellite view (optional)

1. Create a free **ArcGIS Location Platform** account: https://location.arcgis.com/sign-up/
   If it asks for a card, stop: you do not need to pay for this app.
2. In the dashboard, create **API key** credentials. Give it only the **Basemaps** privilege and the
   longest expiry offered. Menu names may differ slightly.
3. Add this line to `.env`:
```
ESRI_API_KEY=your key
```
4. Install again. On the **Run** tab, tap **Satellite** on the map. Tap **Map** to go back.

Satellite needs internet. When the key expires, make a new one and install again.
