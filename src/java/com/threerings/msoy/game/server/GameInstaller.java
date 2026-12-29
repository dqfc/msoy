//
// $Id$

package com.threerings.msoy.game.server;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Properties;

import com.google.common.base.Charsets;
import com.google.common.io.Files;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import com.samskivert.util.StringUtil;

import com.threerings.msoy.game.gwt.ArcadeData;
import com.threerings.msoy.game.gwt.GameGenre;
import com.threerings.msoy.game.server.persist.GameCodeRecord;
import com.threerings.msoy.game.server.persist.GameInfoRecord;
import com.threerings.msoy.game.server.persist.MsoyGameRepository;
import com.threerings.msoy.item.server.persist.LevelPackRecord;
import com.threerings.msoy.item.server.persist.LevelPackRepository;
import com.threerings.msoy.item.data.all.Item;
import com.threerings.msoy.server.ServerConfig;
import com.threerings.msoy.server.persist.MemberRecord;
import com.threerings.msoy.server.persist.MemberRepository;
import com.threerings.msoy.web.server.GenericUploadFile;
import com.threerings.msoy.web.server.UploadFile;
import com.threerings.msoy.web.server.UploadUtil;

import static com.threerings.msoy.Log.log;

/**
 * Adds the games that <code>msoy games add</code> has prepared. Each is in a directory of its own
 * in run/new-games, with a game.properties that says what it is; see portable/games. This does what
 * a person would do on the "My Games" page.
 */
@Singleton
public class GameInstaller
{
    /**
     * Adds everything that's waiting. This talks to the database, so it's only for when the server
     * starts. A game that can't be added is left where it is, and doesn't stop the others.
     */
    public void installNewGames ()
    {
        File[] dirs = new File(ServerConfig.serverRoot, "run/new-games").listFiles();
        if (dirs == null || dirs.length == 0) {
            return;
        }
        // these games belong to whoever set up the server
        MemberRecord owner = _memberRepo.loadMember(1);
        if (owner == null || !owner.isAdmin()) {
            log.warning("Not adding games, the first account isn't an admin.");
            return;
        }
        Arrays.sort(dirs);
        for (File dir : dirs) {
            try {
                int gameId = install(dir, owner);
                File done = new File(ServerConfig.serverRoot, "run/games/" + dir.getName());
                Files.createParentDirs(done);
                Files.write(String.valueOf(gameId), done, Charsets.UTF_8);
                for (File file : dir.listFiles()) {
                    file.delete();
                }
                dir.delete();
                log.info("Added a game", "name", dir.getName(), "gameId", gameId);
            } catch (Exception e) {
                log.warning("Couldn't add a game", "dir", dir, e);
            }
        }
    }

    protected int install (File dir, MemberRecord owner)
        throws IOException
    {
        Properties props = new Properties();
        InputStream in = new FileInputStream(new File(dir, "game.properties"));
        try {
            props.load(new InputStreamReader(in, "UTF-8"));
        } finally {
            in.close();
        }

        // publish all media first, so that a problem there doesn't leave us with half a game
        UploadFile client = publish(new File(dir, "client.swf"));
        File serverFile = new File(dir, "server.abc");
        UploadFile server = serverFile.exists() ? publish(serverFile) : null;
        String[] packs = props.getProperty("packs", "").trim().split("\\s+");
        for (String pack : packs) {
            if (pack.length() > 0) {
                publish(packFile(dir, pack));
            }
        }

        // if we already have this game then this is a newer version of it
        GameInfoRecord info = null;
        String name = props.getProperty("name");
        for (GameInfoRecord grec : _mgameRepo.loadGamesByCreator(owner.memberId)) {
            if (grec.name.equals(name)) {
                info = grec;
            }
        }
        if (info == null) {
            info = new GameInfoRecord();
            info.name = name;
            info.genre = GameGenre.valueOf(props.getProperty("genre"));
            info.creatorId = owner.memberId;
            info.description = props.getProperty("description");
            // the games page only shows games that are known to use our API
            info.integrated = true;
            info.blingPool = true;
            File icon = new File(dir, "icon.png");
            if (icon.exists()) {
                UploadUtil.MediaInfo thumb = UploadUtil.publishImage(
                    Item.THUMB_MEDIA, new GenericUploadFile(icon), false);
                info.thumbMediaHash = StringUtil.unhexlate(thumb.hash);
                info.thumbMimeType = thumb.mimeType;
                info.thumbConstraint = thumb.constraint;
            }
            _mgameRepo.createGame(info);
            if (Boolean.parseBoolean(props.getProperty("featured"))) {
                _mgameRepo.addArcadeEntry(ArcadeData.Portal.MAIN, info.gameId, true);
            }
        }

        for (LevelPackRecord old : _lpackRepo.loadGameOriginals(info.gameId, owner.memberId)) {
            _lpackRepo.deleteItem(old.itemId);
        }
        for (String pack : packs) {
            if (pack.length() > 0) {
                addPack(info, pack, packFile(dir, pack));
            }
        }

        GameCodeRecord code = new GameCodeRecord();
        code.gameId = info.gameId;
        code.isDevelopment = true;
        code.config = props.getProperty("config");
        code.clientMediaHash = StringUtil.unhexlate(client.getHash());
        code.clientMimeType = client.getMimeType();
        if (server != null) {
            code.serverMediaHash = StringUtil.unhexlate(server.getHash());
            code.serverMimeType = server.getMimeType();
        }
        _mgameRepo.updateGameCode(code);
        _mgameRepo.publishGameCode(info.gameId);
        return info.gameId;
    }

    protected void addPack (GameInfoRecord info, String pack, File file)
        throws IOException
    {
        UploadFile media = new GenericUploadFile(file);
        LevelPackRecord record = new LevelPackRecord();
        record.gameId = info.gameId; // so it's for the published game
        record.creatorId = record.ownerId = info.creatorId;
        record.ident = record.name = ident(pack);
        record.description = "";
        record.furniMediaHash = StringUtil.unhexlate(media.getHash());
        record.furniMimeType = media.getMimeType();
        _lpackRepo.insertOriginalItem(record, false);
    }

    protected UploadFile publish (File file)
        throws IOException
    {
        UploadFile upload = new GenericUploadFile(file);
        UploadUtil.publishUploadFile(upload);
        return upload;
    }

    /** Packs are listed as ident=original/path.ext, and are in the directory as ident.ext. */
    protected static File packFile (File dir, String pack)
    {
        return new File(dir, ident(pack) + pack.substring(pack.lastIndexOf('.')));
    }

    protected static String ident (String pack)
    {
        return pack.substring(0, pack.indexOf('='));
    }

    @Inject protected LevelPackRepository _lpackRepo;
    @Inject protected MemberRepository _memberRepo;
    @Inject protected MsoyGameRepository _mgameRepo;
}
