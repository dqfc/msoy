//
// $Id$

package com.threerings.msoy.item.server;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import javax.imageio.ImageIO;

import com.google.common.base.Charsets;
import com.google.common.base.Joiner;
import com.google.common.collect.Lists;
import com.google.common.io.Files;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import com.samskivert.util.StringUtil;

import com.threerings.orth.data.MediaDesc;

import com.threerings.msoy.item.data.all.Avatar;
import com.threerings.msoy.item.data.all.Decor;
import com.threerings.msoy.item.data.all.Furniture;
import com.threerings.msoy.item.data.all.Item;
import com.threerings.msoy.item.data.all.MsoyItemType;
import com.threerings.msoy.item.gwt.CatalogListing;
import com.threerings.msoy.item.server.persist.CatalogRecord;
import com.threerings.msoy.item.server.persist.ItemRecord;
import com.threerings.msoy.item.server.persist.ItemRepository;
import com.threerings.msoy.money.data.all.Currency;
import com.threerings.msoy.room.data.FurniData;
import com.threerings.msoy.room.data.MsoyLocation;
import com.threerings.msoy.room.data.MsoySceneModel;
import com.threerings.msoy.room.server.persist.MsoySceneRepository;
import com.threerings.msoy.room.server.persist.SceneRecord;
import com.threerings.msoy.server.MediaDescFactory;
import com.threerings.msoy.server.ServerConfig;
import com.threerings.msoy.server.persist.MemberRecord;
import com.threerings.msoy.server.persist.MemberRepository;
import com.threerings.msoy.web.server.GenericUploadFile;
import com.threerings.msoy.web.server.UploadFile;
import com.threerings.msoy.web.server.UploadUtil;

import static com.threerings.msoy.Log.log;

/**
 * Adds the items that <code>msoy items add</code> has prepared to the shop, and furnishes rooms with
 * them. Each is in a directory of its own in run/new-items, with an item.properties that says what
 * it is; see portable/items. This does what a person would do on the "My Stuff" page and in a room.
 */
@Singleton
public class ItemInstaller
{
    /**
     * Adds everything that's waiting. This talks to the database, so it's only for when the server
     * starts. Something that can't be added is left where it is, and doesn't stop the rest.
     */
    public void installNewItems ()
    {
        File[] dirs = new File(ServerConfig.serverRoot, "run/new-items").listFiles();
        if (dirs == null || dirs.length == 0) {
            return;
        }
        // these items belong to whoever set up the server
        MemberRecord owner = _memberRepo.loadMember(1);
        if (owner == null || !owner.isAdmin()) {
            log.warning("Not adding items, the first account isn't an admin.");
            return;
        }
        Arrays.sort(dirs);
        // rooms are made of items, so those have to be there first
        for (boolean rooms : new boolean[] { false, true }) {
            for (File dir : dirs) {
                try {
                    Properties props = load(dir);
                    boolean isRoom = "ROOM".equals(props.getProperty("kind"));
                    if (isRoom != rooms) {
                        continue;
                    }
                    String key = dir.getName();
                    int id = isRoom ? installRoom(key, props, owner) : installItem(dir, props, owner);
                    File done = doneFile(key);
                    Files.createParentDirs(done);
                    Files.write(String.valueOf(id), done, Charsets.UTF_8);
                    for (File file : dir.listFiles()) {
                        file.delete();
                    }
                    dir.delete();
                    log.info("Added an item", "name", key, "id", id);
                } catch (Exception e) {
                    if (!rooms) { // otherwise we'd mention it twice
                        log.warning("Couldn't add an item", "dir", dir, e);
                    } else if (dir.exists()) {
                        log.warning("Couldn't add a room", "dir", dir, e);
                    }
                }
            }
        }
    }

    /**
     * Creates an item and lists it in the shop, unless it's there already.
     *
     * @return the id of its listing in the shop.
     */
    protected int installItem (File dir, Properties props, MemberRecord owner)
        throws Exception
    {
        MsoyItemType type = MsoyItemType.valueOf(props.getProperty("kind"));
        ItemRepository<ItemRecord> repo = _itemLogic.getRepository(type);
        int have = installedId(dir.getName());
        if (have != 0 && repo.loadListing(have, false) != null) {
            return have;
        }

        File file = new File(dir, props.getProperty("media"));
        UploadFile upload = new GenericUploadFile(file);
        UploadUtil.publishUploadFile(upload);
        MediaDesc media = MediaDescFactory.createMediaDesc(
            StringUtil.unhexlate(upload.getHash()), upload.getMimeType());

        Item item = type.getClassForType().newInstance();
        item.name = props.getProperty("name");
        item.description = props.getProperty("description");
        item.setPrimaryMedia(media);
        BufferedImage image = media.isImage() ? ImageIO.read(file) : null;
        if (item instanceof Furniture && image != null) {
            // stand on the floor, like the editor on the web page does it
            ((Furniture)item).hotSpotX = (short)(image.getWidth() / 2);
            ((Furniture)item).hotSpotY = (short)image.getHeight();
        } else if (item instanceof Avatar) {
            ((Avatar)item).scale = 1;
        } else if (item instanceof Decor) {
            Decor decor = (Decor)item;
            decor.type = Decor.IMAGE_OVERLAY;
            decor.width = (short)image.getWidth();
            decor.height = (short)image.getHeight();
            decor.depth = Short.parseShort(props.getProperty("depth"));
            decor.horizon = Float.parseFloat(props.getProperty("horizon"));
            decor.hideWalls = true;
            decor.actorScale = decor.furniScale = 1;
        }

        String thumbName = props.getProperty("picture", "");
        if (thumbName.length() > 0 || image != null) {
            File thumbFile = (thumbName.length() > 0) ? new File(dir, thumbName) : file;
            UploadUtil.MediaInfo thumb = UploadUtil.publishImage(
                Item.THUMB_MEDIA, new GenericUploadFile(thumbFile), false);
            item.setThumbnailMedia(MediaDescFactory.createMediaDesc(
                StringUtil.unhexlate(thumb.hash), thumb.mimeType, thumb.constraint));
        }
        if (!item.isConsistent()) {
            throw new IOException("Something's missing or wrong: " + item);
        }

        // the owner gets the original, and the shop a copy that nobody owns
        ItemRecord original = repo.newItemRecord(item);
        original.creatorId = original.ownerId = owner.memberId;
        repo.insertOriginalItem(original, false);
        ItemRecord master = repo.loadOriginalItem(original.itemId);
        master.prepareForListing(null);
        repo.insertOriginalItem(master, true);
        return repo.insertListing(
            master, original.itemId, CatalogListing.PRICING_MANUAL, CatalogListing.MIN_SALES_TARGET,
            Currency.COINS, Integer.parseInt(props.getProperty("coins")),
            System.currentTimeMillis(), 0, 0);
    }

    /**
     * Furnishes the lobby with items from the shop, or a new room if somebody has already decorated
     * the lobby. Does nothing if we did this before and it's still there.
     *
     * @return the id of the room.
     */
    protected int installRoom (String key, Properties props, MemberRecord owner)
        throws Exception
    {
        int have = installedId(key);
        SceneRecord lobby = _sceneRepo.loadScene(SceneRecord.Stock.PUBLIC_ROOM.getSceneId());
        boolean useLobby = lobby != null && lobby.decorId == 0 &&
            _sceneRepo.loadFurni(lobby.sceneId).isEmpty();
        if (!useLobby && have != 0 && _sceneRepo.loadScene(have) != null) {
            return have;
        }

        // make sure that we have everything, so that we don't leave half a room if we don't
        List<Piece> pieces = Lists.newArrayList();
        for (int ii = 1; props.getProperty("furni" + ii) != null; ii++) {
            pieces.add(new Piece(props.getProperty("furni" + ii).trim().split("\\s+")));
        }
        Piece backdrop = new Piece(new String[] { props.getProperty("backdrop") });

        MsoySceneModel model = MsoySceneModel.blankMsoySceneModel();
        model.version = 1;
        model.name = props.getProperty("name");
        model.ownerType = MsoySceneModel.OWNER_TYPE_MEMBER;
        model.ownerId = owner.memberId;
        String[] entrance = props.getProperty("entrance").trim().split("\\s+");
        model.entrance = new MsoyLocation(Double.parseDouble(entrance[0]),
            Double.parseDouble(entrance[1]), Double.parseDouble(entrance[2]), 180);
        model.decor = (Decor)backdrop.take(owner).toItem();

        for (Piece piece : pieces) {
            ItemRecord item = piece.take(owner);
            FurniData furni = new FurniData();
            furni.id = (short)(model.furnis.length + 1);
            furni.itemType = piece.type;
            furni.itemId = item.itemId;
            Item real = item.toItem();
            furni.media = real.getFurniMedia();
            if (real instanceof Furniture) {
                furni.hotSpotX = ((Furniture)real).hotSpotX;
                furni.hotSpotY = ((Furniture)real).hotSpotY;
            }
            furni.loc = new MsoyLocation(piece.number(1), piece.number(2), piece.number(3), 0);
            furni.scaleX = (float)piece.number(4);
            furni.scaleY = Math.abs(furni.scaleX);
            if (piece.words.length > 5) { // a page to go to, and what that's called
                furni.actionType = FurniData.ACTION_URL;
                furni.actionData = piece.words[5] + "||" +
                    Joiner.on(' ').join(Arrays.asList(piece.words).subList(6, piece.words.length));
            }
            model.addFurni(furni);
        }
        SceneRecord scene = lobby;
        if (useLobby) {
            _sceneRepo.furnishScene(lobby, model);
        } else {
            scene = _sceneRepo.insertScene(model);
        }

        // now that we know which room it is, note that the items are in it
        backdrop.repo.markItemUsage(Collections.singleton(model.decor.itemId),
            Item.UsedAs.BACKGROUND, scene.sceneId);
        for (int ii = 0; ii < pieces.size(); ii++) {
            pieces.get(ii).repo.markItemUsage(Collections.singleton(model.furnis[ii].itemId),
                Item.UsedAs.FURNITURE, scene.sceneId);
        }
        _sceneRepo.publishScene(scene.sceneId); // so that it's on the rooms page
        return scene.sceneId;
    }

    /** Returns what we noted when we added this before, or 0 if we didn't. */
    protected static int installedId (String key)
        throws IOException
    {
        File done = doneFile(key);
        return done.exists() ? Integer.parseInt(Files.toString(done, Charsets.UTF_8).trim()) : 0;
    }

    protected static File doneFile (String key)
    {
        return new File(ServerConfig.serverRoot, "run/items/" + key);
    }

    protected static Properties load (File dir)
        throws IOException
    {
        Properties props = new Properties();
        InputStream in = new FileInputStream(new File(dir, "item.properties"));
        try {
            props.load(new InputStreamReader(in, "UTF-8"));
        } finally {
            in.close();
        }
        return props;
    }

    /** Something in a room: KIND/item-name, and where it goes. */
    protected class Piece
    {
        public final String[] words;
        public final MsoyItemType type;
        public final ItemRepository<ItemRecord> repo;
        public final CatalogRecord listing;

        public Piece (String[] words)
            throws Exception
        {
            this.words = words;
            int slash = words[0].indexOf('/');
            type = MsoyItemType.valueOf(words[0].substring(0, slash));
            repo = _itemLogic.getRepository(type);
            int id = installedId(words[0].substring(slash + 1));
            listing = (id == 0) ? null : repo.loadListing(id, true);
            if (listing == null) {
                throw new IOException("This item isn't in the shop: " + words[0]);
            }
        }

        /** Gives the owner one of these from the shop, for free. */
        public ItemRecord take (MemberRecord owner)
        {
            return repo.insertClone(listing.item, owner.memberId, Currency.COINS, 0);
        }

        public double number (int index)
        {
            return Double.parseDouble(words[index]);
        }
    }

    @Inject protected ItemLogic _itemLogic;
    @Inject protected MemberRepository _memberRepo;
    @Inject protected MsoySceneRepository _sceneRepo;
}
