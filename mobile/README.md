# Whirled as a phone app

This wraps your Whirled server in an app for Android or iOS. The app opens your server in a full
screen, in landscape. Flash isn't a problem: Whirled brings [Ruffle], which plays Flash movies
without needing anything from the phone.

Because everything still comes from your server, you don't need to publish a new version of the app
when you change something there.

## What you need

* Your server, up and running, and reachable with **https** ([how to](../README.md#the-better-way-https))
* [Node.js] 22 or newer
* For Android: [Android Studio], on Windows, Mac or Linux
* For iOS: a Mac with Xcode, and to put it in the App Store, an Apple developer account

This is best done on your own computer rather than on the server.

## Making the app

1. Fill in the top of `capacitor.config.json`:
   * `appId`: a name that no other app has, like your domain name backwards: `org.example.whirled`.
     You can't change it once the app is in a store.
   * `appName`: the name under the icon
   * `url`: the address of your server
2. Run this in this folder:

   ```
   npm install
   npm run android
   npm run ios
   ```

   Leave out the one you don't need.
3. For Android, open the `android` folder in Android Studio and press the play button. For iOS, open
   `ios/App/App.xcodeproj` in Xcode, choose your team under *Signing & Capabilities*, and do the same.

To use your own icon, replace the pictures in `icons` before step 2. `icon.png` is 1024 by 1024.
`foreground.png` is for Android, which cuts off the edges, so keep the middle third for the picture.

If you change `capacitor.config.json` later, remove the `android` and `ios` folders and run step 2
again.

## Putting it in the stores

* **Google** and **Apple** want to know how you deal with what people upload and say. Whirled has
  ways to report and block people, and an inbox for support requests.
* **Apple** often refuses apps that only show a website. Say in your notes for the reviewers that
  it's an online world with real time chat and avatars, and give them an account to try.
* **Selling things** in an app has to go through the store. Whirled's own coins are fine, but don't
  turn on buying them with real money.
* The license covers the source code, but says nothing about the name *Whirled* and its characters. So
  choose a name and icon of your own for a public app.

## What has been tested

The Android project builds, and Whirled works in a browser that behaves like a phone: walking around
by touch, chatting with the phone's keyboard, and signing up. The iOS project is made in the same
way, but **has not been tried on an iPhone yet**.

The pages were made for a computer screen, so buttons are small on a phone. You can zoom in with
two fingers. Older phones may find it hard to keep up with busy rooms.

[Android Studio]: https://developer.android.com/studio
[Node.js]: https://nodejs.org/
[Ruffle]: https://ruffle.rs/
