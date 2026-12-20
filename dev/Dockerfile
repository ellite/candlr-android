# Build and test environment: JDK, Android SDK and a headless emulator.
FROM ghcr.io/cirruslabs/android-sdk:35
RUN yes | sdkmanager --licenses >/dev/null \
 && sdkmanager "platforms;android-37.0" "build-tools;37.0.0" "platform-tools" "emulator" "system-images;android-36;google_apis;x86_64" >/dev/null \
 && apt-get update -qq && apt-get install -y -qq libpulse0 libnss3 libxcursor1 libxkbfile1 libgl1 >/dev/null \
 && chmod -R a+rwX "$ANDROID_HOME"
# The SDK the app compiles against; keep in step with app/build.gradle.kts.
RUN sdkmanager "platforms;android-37.1" >/dev/null && chmod -R a+rwX "$ANDROID_HOME"/platforms
