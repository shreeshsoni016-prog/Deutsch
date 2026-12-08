# Daily Deutsch (Android)

Home screen widget + daily notification + offline dictionary (about 980,000 entries,
German<->English from FreeDict, GPL licence) + quiz, saved words, streak. 180 learning words.

## Build the APK with GitHub (no Android Studio)
1. Create a free account at github.com, then New repository (any name, Public or Private).
2. Click "uploading an existing file", drag in everything from this folder (on a computer), Commit.
3. Check that `.github/workflows/build.yml` exists. If not: Add file > Create new file,
   name it `.github/workflows/build.yml`, paste the text of BUILD_WORKFLOW.yml.txt, Commit.
4. Open the Actions tab > "Build APK" > Run workflow. Wait about 5-10 minutes for the green tick.
5. Open the finished run, download the artifact "DailyDeutsch-apk" (a zip), unzip it.
6. Copy app-debug.apk to your phone, tap it, allow "install unknown apps", install.

## Build with Android Studio
1. Download the two FreeDict StarDict files listed in .github/workflows/build.yml into a folder
   `dict_tmp`, extract them, then run: python3 tools/build_dict.py dict_tmp app/src/main/assets/dict.db
2. File > Open this folder, wait for sync, press Run.

If the dictionary step is skipped or fails, the app still builds; the Dict tab will say it is not included.

## Using it
- Long-press the home screen > Widgets > Daily Deutsch.
- Learn tab: pick a category, tap 🔊, Save, or Know it. Quiz tab: 10 questions.
- Turn on "Daily word notification" and allow notifications. It is public, so it shows on the lock screen.
- Dict tab: type any German word (or switch to English) for instant offline results.
  The first open copies the database (a few seconds).
- Learning words: app/src/main/res/raw/words.txt (category|German|English|example).
