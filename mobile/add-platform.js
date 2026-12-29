// Makes the Android or iOS project, and adjusts it for Whirled:
//   node add-platform.js android
//   node add-platform.js ios
const { execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const platform = process.argv[2];
const config = JSON.parse(fs.readFileSync(path.join(__dirname, 'capacitor.config.json'), 'utf8'));
const address = config.server.url;

function stop (message) {
    console.error('\n' + message + '\n');
    process.exit(1);
}

if (platform !== 'android' && platform !== 'ios') {
    stop('Please run this as: npm run android, or: npm run ios');
}
if (/example\.com/.test(address) || /example/.test(config.appId)) {
    stop('Please fill in your own appId, appName and server address in capacitor.config.json.');
}
if (!/^https:\/\//.test(address)) {
    if (platform === 'ios') {
        stop('Apple only allows apps to use https addresses, and this is ' + address);
    }
    console.warn('\nThis uses http, which is fine for a test, but not for an app store.\n');
}
if (fs.existsSync(path.join(__dirname, platform))) {
    stop(`The ${platform} folder is already there. Remove it first if you want a fresh one.`);
}

// Changes part of a file that Capacitor made, and makes sure that it was there.
function change (file, ...changes) {
    let text = fs.readFileSync(path.join(__dirname, file), 'utf8');
    for (const [from, to] of changes) {
        const changed = text.replace(from, to);
        if (changed === text) {
            stop(`${file} isn't what I expected. This was made for Capacitor 8.`);
        }
        text = changed;
    }
    fs.writeFileSync(path.join(__dirname, file), text);
}

const capacitor = path.join(__dirname, 'node_modules', '@capacitor', 'cli', 'bin', 'capacitor');
if (!fs.existsSync(capacitor)) {
    stop('Please run this first: npm install');
}
const cap = (...args) =>
    execFileSync(process.execPath, [capacitor, ...args], { cwd: __dirname, stdio: 'inherit' });
cap('add', platform);

const icons = path.join(__dirname, 'icons');
if (platform === 'android') {
    const main = 'android/app/src/main/';
    // rooms are wide, so the app is always in landscape
    change(main + 'AndroidManifest.xml',
        ['android:name=".MainActivity"',
         'android:name=".MainActivity"\n            android:screenOrientation="sensorLandscape"']);
    if (address.startsWith('http:')) {
        change(main + 'AndroidManifest.xml',
            ['<application', '<application\n        android:usesCleartextTraffic="true"']);
    }
    // show the whole width of the pages, like browsers on phones do
    const java = main + 'java/' + config.appId.replace(/\./g, '/') + '/MainActivity.java';
    fs.writeFileSync(path.join(__dirname, java), `package ${config.appId};

import android.os.Bundle;
import android.webkit.WebSettings;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WebSettings settings = getBridge().getWebView().getSettings();
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
    }
}
`);
    // Android makes the smaller sizes of the icon by itself
    const res = path.join(__dirname, main, 'res');
    for (const size of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi']) {
        fs.rmSync(path.join(res, 'mipmap-' + size), { recursive: true });
    }
    for (const name of ['ic_launcher', 'ic_launcher_round', 'ic_launcher_foreground']) {
        const icon = name === 'ic_launcher_foreground' ? 'foreground.png' : 'icon.png';
        fs.copyFileSync(path.join(icons, icon), path.join(res, 'mipmap-xxxhdpi', name + '.png'));
    }
    change(main + 'res/values/ic_launcher_background.xml', [/#[0-9A-Fa-f]{6}/, '#8AC6E3']);
} else {
    change('ios/App/App/Info.plist',
        [/(<key>UISupportedInterfaceOrientations(~ipad)?<\/key>\s*<array>)[\s\S]*?(<\/array>)/g,
         '$1\n\t\t<string>UIInterfaceOrientationLandscapeLeft</string>\n' +
         '\t\t<string>UIInterfaceOrientationLandscapeRight</string>\n\t$3\n' +
         '\t<key>UIRequiresFullScreen$2</key>\n\t<true/>']);
    fs.copyFileSync(path.join(icons, 'icon.png'), path.join(__dirname,
        'ios/App/App/Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png'));
}

const error = path.join(__dirname, 'www', 'error.html');
fs.writeFileSync(error, fs.readFileSync(error, 'utf8')
    .replace(/location\.href = '[^']*'/, `location.href = '${address}'`));
cap('sync', platform);
console.log(platform === 'android' ?
    '\nDone. Now open the android folder in Android Studio.\n' :
    '\nDone. Now open ios/App/App.xcodeproj in Xcode.\n');
