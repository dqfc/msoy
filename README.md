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
temporary files. It doesn't touch `/tmp` or your home directory, so an external disk works well.
Just make sure of two things:

* The disk is formatted as **ext4** (or another Linux file system). exFAT, FAT and NTFS can't store
  the file permissions that the database insists on.
* The path has **no spaces**, so `/mnt/usb/whirled` rather than `/mnt/My Disk/whirled`.

Setup checks all this, and tells you what to do if something isn't right.

## Getting started

Do this as an ordinary user, not as root:

```
sudo apt install git curl xz-utils
cd /mnt/usb
git clone https://github.com/dqfc/msoy.git whirled
cd whirled
./setup.sh
```

Setup asks for the address people will use, and for an email address and password for your own
account. Then it downloads about 400 MB and builds everything, which takes a few minutes. After
that:

| To do this         | Run          |
|--------------------|--------------|
| Start Whirled      | `./start.sh` |
| Stop Whirled       | `./stop.sh`  |
| Set it up again    | `./setup.sh` |
| Get a new version  | `./update.sh` |

`start.sh` tells you the address to open. Log on with the account you chose. **It's in charge of
the whole server**, which is why setup makes it before anyone else can visit. You'll see an *Admin*
link at the top of the page.

You can safely run `./setup.sh` as often as you like. It carries on where it left off, and never
touches accounts or uploads.

## Settings

They're all in `whirled.conf`, which setup makes for you:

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

After a change, run `./stop.sh` and `./start.sh`. If you changed the address or a port, run
`./setup.sh` in between, as those are built into the pages.

### Logging on with Discord

You can add a "Connect with Discord" button to the pages where people log on. It takes about five
minutes:

1. Go to the [Discord developer portal](https://discord.com/developers/applications) and choose
   *New Application*. People see the name you give it when Discord asks them if this is OK.
2. Open *OAuth2*. Under *Redirects*, add your address with `/discord/callback` after it, such as
   `https://whirled.example.com/discord/callback` or `http://192.168.1.20:8080/discord/callback`. It
   has to be exactly the address that `./start.sh` shows, including the port.
3. Copy the *Client ID*, and get the *Client Secret* with *Reset Secret*. Put both in
   `whirled.conf`, and keep the secret to yourself:

   ```
   DISCORD_ID=123456789012345678
   DISCORD_SECRET=your-secret
   ```
4. Run `./stop.sh` and `./start.sh`.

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

Then put the whole address in `whirled.conf`, `ADDRESS="https://whirled.example.com"`, and run
`./stop.sh`, `./setup.sh` and `./start.sh`. Now only ports 80 and 443 need to be open.

## Looking after it

### Start it with the computer

Run `crontab -e` as the user that owns the Whirled folder, and add this line with your own path:

```
@reboot sleep 30; /mnt/usb/whirled/start.sh
```

The `sleep` gives an external disk time to appear. Make sure it's in `/etc/fstab`, so that it's
there without anyone logging on. If the server ever crashes, it restarts by itself.

### Back it up

Everything that matters is in these places:

* `run/database`: accounts, rooms, items and messages
* `pages/media`: everything people uploaded
* `whirled.conf`, `run/server-secret` and `run/database-secret`: settings and passwords

Stop Whirled first, or the copy of the database may be useless:

```
./stop.sh
umask 077
tar czf /mnt/backup/whirled-$(date +%F).tar.gz whirled.conf run/*-secret run/database pages/media
./start.sh
```

That file has everyone's data in it, so only you can read it. To restore it, get a fresh copy of Whirled, unpack the backup in its folder
**before** running `./setup.sh`, and then set it up as usual:

```
tar xzf /mnt/backup/whirled-2027-01-31.tar.gz
touch run/admin-chosen run/database-ready
./setup.sh
```

### Move it

Stop it and move the folder, or plug the disk into another computer. That's all. If the address
changes, edit `whirled.conf` and run `./setup.sh`.

### Update it

```
./update.sh
```

This gets the latest version, builds it and starts it, so Whirled is away for a few minutes. If the
new version can't be built or doesn't start, you automatically get the old one back, with all your
data. Updating is still a good moment to [make a backup](#back-it-up).

### Remove it

Stop it and delete the folder. There's nothing anywhere else.

## When something goes wrong

The scripts try to say what's wrong in plain words. If that's not enough, look in `run/logs`:

| File                | What's in it                                         |
|---------------------|------------------------------------------------------|
| `setup.log`         | Everything that happened during setup                |
| `whirled.log`       | What the server is doing (yours to read first)       |
| `console.log`       | Crashes, and why the server wouldn't start           |
| `database.log`      | The database                                         |

**The page opens, but the room stays empty.** The browser can't reach the WebSocket port. Check that
port 47680 is open, or with HTTPS, that your web server passes on `/world-socket`.

**It works on the server, but not from other computers.** `ADDRESS` is probably `localhost`. Change it
to the server's name or IP address, and run `./setup.sh`.

**A port is already in use.** Choose another one in `whirled.conf`, and run `./setup.sh`.

**No mail arrives.** Whirled only sends mail if you fill in `MAIL_SERVER`. It hands its mail over
without a password, so most people install Postfix on the same computer (`MAIL_SERVER=localhost`),
and let that send it on through their mail provider.

**Someone forgot their password, and there's no mail server.** For now, you need one for that.

## Good to know

### Flash uploads

Avatars, toys and furniture can be Flash movies. Those are programs, and they run in the browser of
everyone who sees them. Adobe's Flash Player kept them apart from the rest of the page. Ruffle
doesn't, so a nasty one could act as the person looking at it, for example by spending their coins.

That's why **only admins and support staff can upload Flash movies**, unless you set
`OPEN_FLASH_UPLOADS=true`. Do that only if you trust everyone who has an account. Pictures and music
are always fine, and everyone can have Whirled turn a picture into a simple avatar or pet.

### What doesn't work

* **Games that need their own program on the server**, which are most of the multiplayer ones. That
  part ran on software from Adobe that isn't available any more.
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
| `portable`                         | What `setup.sh` and `start.sh` use to do their work    |

Most features have a folder of their own in the server (`room`, `item`, `money`, `group`), with the
same parts inside: `data` for live objects, `gwt` for what the web pages can ask, `server` for the
logic and `server/persist` for the database.

After changing something, run `./stop.sh`, `./setup.sh` and `./start.sh`. The code is compiled for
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
