# Whirled

Welcome! Whirled is an online world that people build together. Everyone gets rooms to decorate,
an avatar to walk around with, and friends to chat with. There are groups, forums, mail, a shop
where people sell what they make, and games.

Three Rings ran it at whirled.com and later shared the source code. This version lets you run your
own, on an ordinary Linux server. Your visitors need nothing but a web browser: the parts that were
made with Flash now run in [Ruffle], which comes with it.

* [What you need](#what-you-need)
* [Getting started](#getting-started)
* [Settings](#settings)
* [Opening it to the internet](#opening-it-to-the-internet)
* [Looking after it](#looking-after-it)
* [When something goes wrong](#when-something-goes-wrong)
* [Good to know](#good-to-know)
* [Phone apps](#phone-apps)
* [For developers](#for-developers)

## What you need

* **Ubuntu 20.04 or newer**, on a 64-bit Intel or AMD computer. Similar Linux systems should work.
* **About 1 GB of disk space** once it's running, and 2.5 GB free during setup. What people upload
  comes on top of that.
* **2 GB of memory**. Setup is the hungry part; the server itself uses less.
* **An internet connection** during setup.

You don't need to install Java, a database or a web server. Setup downloads its own copies and
keeps them in the Whirled folder. **Everything stays in that folder**: programs, data, logs and
temporary files. It doesn't touch `/tmp`, so an external disk works well. The only things outside it
are the small `msoy` command, and a note of where the folder is. Just make sure of two things:

* The disk is formatted as **ext4** (or another Linux file system). exFAT, FAT and NTFS can't store
  the file permissions that the database insists on.
* The path has **no spaces**, so `/mnt/usb/whirled` rather than `/mnt/My Disk/whirled`.

Setup checks all this, and tells you what to do if something isn't right.

## Getting started

Do this as an ordinary user, not as root. Whirled can go in any folder, such as one on an external
disk:

```
sudo apt install git curl xz-utils
git clone https://github.com/dqfc/msoy.git /mnt/usb/whirled
/mnt/usb/whirled/msoy
```

That last line is the `msoy` command, which does everything from here on. The first time, it asks:

* where your Whirled files are. The folder it's in is already filled in, so just press Enter.
* whether to make `msoy` work from any folder. Say yes, and you can type just `msoy` from now on. You
  may need to log out and in again first.
* whether to set up Whirled. That asks for the address people will use, and for an email address and
  password for your own account. Then it downloads about 400 MB and builds everything, which takes a
  few minutes.

When it has started, it tells you the address to open. Log on with the account you chose. **It's in
charge of the whole server**, which is why setup makes it before anyone else can visit. You'll see
an *Admin* link at the top of the page.

### What `msoy` can do

| Command               | What it does                                                          |
|-----------------------|-----------------------------------------------------------------------|
| `msoy start`          | Starts Whirled                                                        |
| `msoy stop`           | Stops Whirled                                                         |
| `msoy restart`        | Does both, for example after changing a setting                       |
| `msoy status`         | Is it running? How much disk and memory does it use?                  |
| `msoy logs`           | Shows what the server is doing                                        |
| `msoy setup`          | Sets it up, or sets it up again                                       |
| `msoy config`         | Opens the [settings](#settings) in nano                               |
| `msoy update`         | [Gets the latest version](#update-it)                                 |
| `msoy password EMAIL` | Gives someone a new password                                          |
| `msoy games`          | Shows the [games](#games) you can add, and adds them                   |
| `msoy items`          | The same for [avatars, furniture and the lobby](#things-for-the-shop) |
| `msoy backup`         | [Saves everything in one file](#back-it-up)                           |
| `msoy restore FILE`   | Puts it back                                                          |
| `msoy autostart on`   | [Starts Whirled along with the computer](#start-it-with-the-computer) |
| `msoy dir`            | Shows where your Whirled files are, and lets you change that          |
| `msoy install`        | Makes `msoy` work from any folder                                     |

You can safely run `msoy setup` as often as you like. It carries on where it left off, and never
touches accounts or uploads.

If the folder belongs to another user, put `sudo` in front, with the whole path:
`sudo /mnt/usb/whirled/msoy start`. Whirled then runs as the owner of the folder, never as root.

## Settings

Run `msoy config`. It opens them in nano, checks what you changed, and offers to restart Whirled:

| Setting              | What it does                                                     | Normally      |
|----------------------|------------------------------------------------------------------|---------------|
| `ADDRESS`            | The name or IP address people type to get here                   | what you chose |
| `HTTP_PORT`          | The port for web pages                                           | `8080`        |
| `WEB_SOCKET_PORT`    | The port for everything that happens in rooms                    | `47680`       |
| `MEMORY`             | How much memory the server may use                               | `512M`        |
| `CAPTCHA`            | Whether people must type distorted letters to sign up            | `true`        |
| `DISCORD_ID`, `DISCORD_SECRET` | Lets people [log on with Discord](#logging-on-with-discord) | off           |
| `OPEN_FLASH_UPLOADS` | Whether everyone may upload Flash movies ([read this first](#flash-uploads)) | `false` |
| `MAIL_SERVER`        | The mail server for things like forgotten passwords              | none          |
| `MAIL_FROM`          | The address that mail comes from                                 |               |

After changing the address or a port, restarting takes a few minutes, as those are built into the
pages. The settings are in the file `whirled.conf`, if you'd rather use another editor. In that case,
run `msoy restart` yourself.

### Logging on with Discord

You can add a "Connect with Discord" button to the pages where people log on. It takes about five
minutes:

1. Go to the [Discord developer portal](https://discord.com/developers/applications) and choose
   *New Application*. People see the name you give it when Discord asks them if this is OK.
2. Open *OAuth2*. Under *Redirects*, add your address with `/discord/callback` after it, such as
   `https://whirled.example.com/discord/callback` or `http://192.168.1.20:8080/discord/callback`. It
   has to be exactly the address that `msoy status` shows, including the port.
3. Copy the *Client ID*, and get the *Client Secret* with *Reset Secret*. Put both
   in the settings with `msoy config`, and keep the secret to yourself:

   ```
   DISCORD_ID=123456789012345678
   DISCORD_SECRET=your-secret
   ```
4. Save, and say yes when it offers to restart Whirled.

Whoever is new gets an account with their Discord name and picture. They skip the captcha. People
who already have an account can connect it to Discord on their account page. Whirled only learns
someone's name, picture and id, not their email address, messages or servers.

## Opening it to the internet

### The simple way

Let people reach two ports: **8080** and **47680**. With Ubuntu's firewall:

```
sudo ufw allow 8080/tcp
sudo ufw allow 47680/tcp
```

The database and the world server also use ports (47654 and 47624), but only listen to the computer
itself.

### The better way: HTTPS

Without HTTPS, passwords cross the internet unprotected. So for more than a few friends on your own
network, put a web server in front of Whirled that takes care of HTTPS. [Caddy] is the easiest, as
it gets certificates by itself. This is the whole `Caddyfile`:

```
whirled.example.com {
    reverse_proxy /world-socket localhost:47680
    reverse_proxy localhost:8080
}
```

If you prefer nginx, put this in your `server` block:

```
location / {
    proxy_pass http://localhost:8080;
    proxy_set_header Host $host;
    client_max_body_size 100m;
}
location /world-socket {
    proxy_pass http://localhost:47680;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_read_timeout 1h;
}
```

Then run `msoy config` and change the address to the whole thing,
`ADDRESS="https://whirled.example.com"`. Now only ports 80 and 443 need to be open.

## Looking after it

### Start it with the computer

```
msoy autostart on
```

If it's on an external disk, make sure that's in `/etc/fstab`, so that it's there without anyone
logging on. Whirled waits up to five minutes for it. If the server ever crashes, it restarts by
itself.

### Back it up

```
msoy backup /mnt/backup
```

This makes a file with all accounts, rooms, messages, uploads and settings, called something like
`whirled-2027-01-31-0400.tar.gz`. Whirled stops for a moment while that happens. The file has
everyone's data in it, so only you can read it. Keep it on another disk.

To put it back, also on another computer:

```
msoy restore /mnt/backup/whirled-2027-01-31-0400.tar.gz
```

On a new computer, do that instead of setting it up: get the files as in
[Getting started](#getting-started), and say no when `msoy` offers to set up Whirled. If you already
have accounts there, they're moved to `run/before-restore` and not deleted.

### Move it

Run `msoy stop`, move the folder or plug the disk into another computer, and tell `msoy` where it is
now with `msoy dir`. If the address changes, run `msoy config`.

### Update it

```
msoy update
```

This gets the latest version, builds it and starts it, so Whirled is away for a few minutes. If the
new version can't be built or doesn't start, you automatically get the old one back, with all your
data. Updating is still a good moment to [make a backup](#back-it-up).

### Remove it

Run `msoy autostart off` and `msoy stop`, and delete the folder. The `msoy` command itself is in
`~/.local/bin` or `/usr/local/bin`, and its note of where the folder is in `~/.config/msoy`.

## When something goes wrong

`msoy` tries to say what's wrong in plain words. If that's not enough, look at the logs:

| Command              | What you see                                         |
|----------------------|------------------------------------------------------|
| `msoy logs`          | What the server is doing (look here first)           |
| `msoy logs console`  | Crashes, and why the server wouldn't start           |
| `msoy logs setup`    | Everything that happened during setup                |
| `msoy logs database` | The database                                         |

They're files in the folder `run/logs`.

**The page opens, but the room stays empty.** The browser can't reach the WebSocket port. Check that
port 47680 is open, or with HTTPS, that your web server passes on `/world-socket`.

**It works on the server, but not from other computers.** `ADDRESS` is probably `localhost`. Change it
to the server's name or IP address with `msoy config`.

**A port is already in use.** Choose another one with `msoy config`.

**No mail arrives.** Whirled only sends mail if you fill in `MAIL_SERVER`. It hands its mail over
without a password, so most people install Postfix on the same computer (`MAIL_SERVER=localhost`),
and let that send it on through their mail provider.

**Someone forgot their password, and there's no mail server.** Give them a new one with
`msoy password`, followed by their email address. That restarts Whirled. They can change it on their
account page.

## Good to know

### Flash uploads

Avatars, toys and furniture can be Flash movies. Those are programs, and they run in the browser of
everyone who sees them. Adobe's Flash Player kept them apart from the rest of the page. Ruffle
doesn't, so a nasty one could act as the person looking at it, for example by spending their coins.

That's why **only admins and support staff can upload Flash movies**, unless you set
`OPEN_FLASH_UPLOADS=true`. Do that only if you trust everyone who has an account. Pictures and music
are always fine, and everyone can have Whirled turn a picture into a simple avatar or pet.

### Things for the shop

The shop on a new server is empty, and so is the lobby, the room where everybody arrives. Three Rings
made plenty to fill them with:

```
msoy items                      shows what there is
msoy items add goth-girl pug    adds an avatar and a pet
msoy items add furniture        adds one kind: avatars, pets, toys, furniture or backdrops
msoy items add lobby            turns the lobby into a bar, with a pool table
msoy items add all              adds everything
```

This takes less than a minute. The items come from the same place as the [games](#games), so what it
says there about the license is true here too. Everything belongs to the first admin account, so
that's who can change the prices. They're the lowest that Whirled allows, from 10 to 200 coins, and
new members start with 1000.

If you've already decorated the lobby then it stays the way it is, and the bar becomes a room of its
own.

### Games

A new server has no games, but you can add some classics that Three Rings made for Whirled, such as
Corpse Craft and Dictionary Attack. `msoy games` shows them, and this adds two, or all of them:

```
msoy games add corpse-craft reversi
msoy games add all
```

This takes less than a minute. It gets their source code from [Three Rings' archive][games], builds
them, restarts Whirled and puts them on the *Games* page. The archive doesn't say what you may do
with the games: it has no license of its own, unlike Whirled, which it was split off from in 2007. If
that matters to you, ask Grey Havens, who published both.

Trophies aren't included; you can add those at `#edgames-m`. Two games in the archive are left out on
purpose. Laws & Disorder belongs to somebody else, who allowed Three Rings to use it on whirled.com
only. Locksmith was never finished after a rewrite, so it can't be played.

Whoever has a game made for Whirled can add it at `#edgames-m`, for example
`http://localhost:8080/#edgames-m`.

Many multiplayer games have a part that runs on the server, which keeps the score and stops people
from cheating. That part is a file that ends in `.abc`, and you add it on the game's *Code* tab.
Whirled runs it with [Thane], the program Three Rings made for this. Each of those games gets a
process of its own while people play it.

A game's server side is a program on *your* computer. Thane gives it no way to read your files, but
it can open network connections. Thane is also from 2009, and nobody has looked for security problems
in it for years. So **only admins and support staff can upload one**, whatever you set
`OPEN_FLASH_UPLOADS` to. Only use those from people you trust.

### What doesn't work

* **Some Flash movies.** Ruffle understands most of them, but not all.
* **Whirled rooms embedded in other websites**.
* **Logging on with Facebook** needs work. The code is from 2011, and Facebook has changed since. It
  hasn't been tried with a real Facebook app, and probably can't make accounts for new people. The
  button only shows if you set it up.

### Support requests

Messages that people send from the *Help* page end up in an inbox for support staff. Admins find it
at `#support-admin`, for example `http://localhost:8080/#support-admin`.

## Phone apps

Whirled works in the browser of a phone. To put it in an app store, see [mobile](mobile/README.md),
which wraps it in an app for Android and iOS.

## For developers

Whirled is big: a Java server, a Flash client in ActionScript, and web pages made with [GWT].

| Where                              | What                                                   |
|------------------------------------|--------------------------------------------------------|
| `src/java/com/threerings/msoy`     | The server, and what it shares with the clients        |
| `src/as/com/threerings/msoy`       | The world client, in ActionScript                      |
| `src/gwt/client`                   | The web pages                                          |
| `pages`                            | Files that the web server hands out                    |
| `portable`                         | What the `msoy` command uses to do its work            |
| `src/thane`                        | The program that runs the server side of games         |

Most features have a folder of their own in the server (`room`, `item`, `money`, `group`), with the
same parts inside: `data` for live objects, `gwt` for what the web pages can ask, `server` for the
logic and `server/persist` for the database.

After changing something, run `msoy setup`. The code is compiled for
Java 6 to 8, Flex 3 and GWT 2.6. `build.xml` and `pom.xml` describe how it was built at Three Rings.
They're here for reference, but no longer work, because some of what they need is gone.

A browser can't open the plain connections that the world client uses. Ruffle turns them into
WebSockets, and `WebSocketBridge.java` in the server turns them back.

To ask for a captcha somewhere other than the sign up page, see `CaptchaServlet.java`.

## License

Whirled is available under the BSD license, see [LICENSE](LICENSE). Setup downloads other software
that has licenses of its own. Two of those libraries by Three Rings, *orth* and *whirled-sdk*, are
public but ask not to be redistributed. So please share this source code, rather than a copy of a
folder that has been set up.

[Caddy]: https://caddyserver.com/
[GWT]: https://www.gwtproject.org/
[Ruffle]: https://ruffle.rs/
[games]: https://github.com/greyhavens/whirled-projects
[Thane]: https://github.com/greyhavens/thane
