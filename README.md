# Tetnic for Android and iPhone

The phone app for [tetnic](https://github.com/DGUINAN/tetnic), an AI that lives with you on your own computer. Talk with your AI, read its memories, look after your wallets, and approve what needs your yes.

The Android app is in `android`, the iPhone app in `ios`. Both share most of their code. The iPhone app is young and has been tried much less.

## Connect it

The front page of every tetnic shows a code. Scan it with the app and you are in. The app remembers that tetnic and opens it the next time.

## Your keys stay on your phone

The app makes the keys of its wallets on the phone, and they do not leave it. Write the recovery words down on paper: without them, nobody can bring a lost wallet back, and neither can we.

## Build it

**Not possible yet.** The app needs two finished libraries of tetnic (`tetnic-apis` and `vog-mcl`, in `android/app/libs`). They come with the first release of tetnic. Until then you can read everything here, but not build it. With the libraries in place, this is how it goes; for the iPhone see [ios/README.md](ios/README.md).

You need OpenJDK 21 and the Android SDK (platform 35, build tools 35.0.0).

```bash
cd android
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
echo "sdk.dir=$HOME/android-sdk" > local.properties
./gradlew :app:testProdDebugUnitTest
./gradlew :app:assembleProdDebug
```

GraalVM does not work for this build. A few tests need the native libraries for your computer; without them they are skipped. To run them, set `TETNIC_LIB` to the folder that has them.

An app you build yourself has your own signature, so Android will not install it over ours. Write down your recovery words before you remove either one.

## What is open here, and what is not

The app is open source under the Apache 2.0 licence. The two libraries that are still missing in `android/app/libs` are finished parts of tetnic, whose source is not public at this time. The native libraries are built from open projects; see [NOTICE](NOTICE).

## Something is broken, or you have an idea

Please use the [issues](https://github.com/DGUINAN/tetnic/issues) and [discussions](https://github.com/DGUINAN/tetnic/discussions) of tetnic itself, so everything is in one place. A security problem belongs in neither: see [SECURITY.md](https://github.com/DGUINAN/tetnic/blob/main/SECURITY.md).
