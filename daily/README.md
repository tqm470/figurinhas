# Daily 📝

A tiny Android app for daily tasks and notes. No alarms, no notifications, no account, no internet permission.

- **Tasks per day** with a checkbox. Tick them off day by day.
- **Repeat patterns**: one day only, every *N* days, weekly on chosen weekdays (every *N* weeks), or monthly on a day of the month (every *N* months; 12 gives yearly). Optional end date.
- **Delete choices** for repeating tasks: just this day, this day and later, or the whole task.
- **A free board for every day**: write anything, and add photos from the gallery or the camera, or share photos into Daily from any app.
- Week strip with each day's progress, swipe left/right to change day, tap the date for a calendar, ☰ lists all tasks.

## Small and fast on purpose

Plain Java on the built-in Android widgets: no AndroidX, no Kotlin, no Compose, no libraries.
The release APK is about **30 KB** and starts instantly.

All data is one text file (`files/data.txt`, written atomically) plus copied photos in `files/images/`.
The model and its repeat rules (`Store.java`) have no Android dependencies and are unit-tested on the JVM.

## Build

```bash
./gradlew :daily:assembleRelease      # daily/build/outputs/apk/release/daily-release.apk
./gradlew :daily:testDebugUnitTest
```

CI publishes `Daily.apk` next to `Figurinhas.apk` on the Releases page, signed with the same key.
