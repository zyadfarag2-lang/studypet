# Study Pet for Android

The same pixel pet as the desktop version, living on top of every app on your phone:

* walks along the bottom of the screen, sleeps, dances, eats, studies at a desk with you
* pick it up and throw it: it tumbles, lands and gets hurt (or not, depending on how high)
* Missions with animated rewards (tea, snack, dance party, 10-min break, gaming time)
* **Social-media guard**: when you open TikTok / Facebook / Instagram / Snapchat / X / Reddit... the pet
  runs in, yells at you, throws stuff across the screen, and then the app sends you back to the home
  screen and kills the app.
* dog, snowman + snow, "Is there a match today?" jersey question, shake-the-phone earthquake,
  low-battery and charging comments

## Build the APK

### Option A - Android Studio (easiest)
1. Install Android Studio, then **File > Open** and pick this folder (`StudyPet`).
2. Wait for the Gradle sync (it downloads what it needs).
3. Plug in your phone (USB debugging on) and press **Run**, or use **Build > Build APK(s)**
   and copy `app/build/outputs/apk/debug/app-debug.apk` to the phone.

### Option B - GitHub Actions (no Android Studio)
1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab, run **Build APK**, then download the artifact `StudyPet-debug-apk`.

## First run (3 permissions)
1. **Display over other apps** - lets the pet appear above other apps.
2. **Accessibility > Study Pet > On** - this is the "access" that lets the pet see which app is open
   and send you home. On Android 13+ the switch can be greyed out for apps installed from an APK:
   open *Settings > Apps > Study Pet > (three dots) > Allow restricted settings*, then try again.
3. **Notifications** - Android requires a notification for the always-on pet.

Then press **TURN PET ON**. Choose which apps get blocked in the list inside the app.
For the pet to survive in the background, set battery usage for Study Pet to "Unrestricted"
(Xiaomi / Huawei / Samsung kill background apps aggressively).

## Good to know
* Android does not let any app force-close another app without root. The pet sends you to the home screen
  and kills the app's background process, which has the same effect. If you re-open the app it happens again.
* Turn "Only block while I'm studying" on if you only want the guard during study sessions.
* You can turn the accessibility switch off any time. The service never reads or stores your screen content.
* This is a personal sideloaded app - Google Play does not allow apps that close other apps.
