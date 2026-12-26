# SummerCam '05

Camera (Camera2 + OpenGL ES), galerij, QR-overdracht en een Android-launcher in Kotlin + Jetpack Compose.
Android 10 of nieuwer.

## APK bouwen via GitHub (niets installeren)
1. Maak op github.com een nieuwe **publieke** repository.
2. Zet bij *Settings → Pages → Source* de keuze **GitHub Actions**.
3. Upload de **inhoud** van deze map (*Add file → Upload files*). Let op de verborgen map `.github`
   (Mac: Cmd+Shift+. ; Windows: Verborgen items tonen).
4. Open het tabblad **Actions**. Na het bouwen staat onderaan de run `SummerCam05-apk`.
   Uitpakken, `SummerCam05.apk` op de telefoon zetten en installeren.

De site komt vanzelf op `https://<gebruikersnaam>.github.io/<repo>/` en dat adres zit al in de app.

## Zelf bouwen met Android CLI
Nodig: JDK 17+ en Android CLI (https://developer.android.com/tools/agents/android-cli/download).

    android sdk install platforms/android-37.0 build-tools/36.0.0
    # zet ANDROID_HOME naar je SDK-map (zie: android info)
    ./gradlew :app:assembleRelease -PsiteUrl=https://jouw-site/
    # resultaat: app/build/outputs/apk/release/app-release.apk

Zonder `-PsiteUrl` vraagt de app zelf om het adres.

## Gebruik
- **Startscherm instellen:** knop "Maak mijn startscherm".
- **Geheim menu:** tik 5x snel op de zon rechtsboven.
- **Terug naar je oude launcher:** geheim menu → "Ander startscherm".
- **QR delen:** scan de code met het andere apparaat en houd het QR-scherm open.
  Lukt het niet, zet beide apparaten op hetzelfde wifi-netwerk.
  Deel de link niet met anderen: wie hem heeft, kan de gedeelde bestanden ophalen zolang het scherm open is.
- **Galerij:** lang indrukken om alleen bepaalde foto's te delen.

`signing/sideload.keystore` is een testsleutel voor eigen gebruik (in een publieke repo kan iedereen hem zien).
Gebruik hem niet voor de Play Store.
