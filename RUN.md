# Run the app on your phone (PowerShell, from d:\Gym App)

```powershell
$adb = "D:\App-Devlopment-Setup\Android\Sdk\platform-tools\adb.exe"

# 1. Check the phone is listed
& $adb devices

# 2. Build the fast (release) version and install it
.\gradlew.bat installRelease

# 3. Open it
& $adb shell am start -n com.gymapp/.MainActivity
```

## If the phone is not listed
Turn on Developer options > Wireless debugging, then:

```powershell
& $adb pair <ip>:<pairing-port>    # only if it was unpaired; type the 6-digit code
& $adb connect <ip>:<port>         # port shown on the main Wireless debugging screen
```

## While developing
```powershell
.\gradlew.bat installDebug               # quicker to build, but the UI is less smooth
& $adb logcat -s AndroidRuntime:E        # shows the error if the app crashes
```

## Phone settings (MIUI)
- `INSTALL_FAILED_USER_RESTRICTED`: turn on Developer options > Install via USB, and accept the popup.
- Settings > Apps > Gym App: turn on Autostart, set Battery saver to No restrictions (keeps run tracking alive).
