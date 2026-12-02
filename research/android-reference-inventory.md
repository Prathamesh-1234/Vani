# Laptop and Android reference inventory

The ecommerce app at D:/My ecommerce/MyEcommerceApp was inspected as a reference for building Android software on the existing laptop. The checkout uses React Native with TypeScript and Kotlin Android entry points. It includes navigation, local app storage, test examples, and a sample REST client. The inspected manifest and source showed no existing microphone, Bluetooth voice session, speech model, wake word, or speaker profile implementation.

The laptop has the Android SDK at C:/Android/Sdk with platform and Build Tools 36, NDK 27.1.12297006, CMake 3.22.1, and ADB. Java 17, Node.js 22, npm 11, and a Gradle 9.4.1 wrapper cache were present. The ecommerce configuration requests compile SDK 37 and Build Tools 37.0.0, which were absent from the inspected SDK. No build of the ecommerce checkout was run.

ADB listed zero devices. The user confirmed that the phone was disconnected and shared the project for reference. The Galaxy M35 firmware, headset behavior, and model performance remain hardware validation items.
