//
// $Id$

package com.threerings.msoy.web.server;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import com.google.common.hash.Hashing;
import com.google.inject.Singleton;

import com.samskivert.io.StreamUtil;

import com.threerings.msoy.server.ServerConfig;

/**
 * Whirled makes avatars and pets out of pictures, by putting the picture in a package with a movie
 * of its own. This recognizes those packages, so that people who may not upload movies can still
 * upload these.
 */
@Singleton
public class RemixChecker
{
    /**
     * Returns a clean copy of this package if it only has pictures and settings in it, along with
     * the movies that come with Whirled. Returns null if there's anything else.
     *
     * This makes a new package rather than approving the one we got, because a strange one might
     * look different to the program that opens it than it does to us.
     */
    public byte[] clean (InputStream in)
        throws IOException
    {
        Map<String, byte[]> files = Maps.newLinkedHashMap();
        ZipInputStream zip = new ZipInputStream(in);
        try {
            int total = 0;
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                byte[] data = read(zip, MAX_SIZE - total);
                if (data == null || files.size() >= MAX_FILES || !isFine(entry.getName(), data) ||
                        files.put(entry.getName(), data) != null) {
                    return null;
                }
                total += data.length;
            }
        } catch (IllegalArgumentException iae) {
            return null; // it has names in it that aren't text
        } finally {
            StreamUtil.close(zip);
        }
        return files.containsKey(SETTINGS) ? write(files) : null;
    }

    protected boolean isFine (String name, byte[] data)
        throws IOException
    {
        if (name.equals(SETTINGS)) {
            return true;
        }
        // go by what's in the file, as Flash does; it doesn't care what the file is called
        return startsWith(data, 0x89, 'P', 'N', 'G') || startsWith(data, 0xFF, 0xD8, 0xFF) ||
            startsWith(data, 'G', 'I', 'F', '8') || ourMovies().contains(hash(data));
    }

    protected static boolean startsWith (byte[] data, int... start)
    {
        if (data.length < start.length) {
            return false;
        }
        for (int ii = 0; ii < start.length; ii++) {
            if ((data[ii] & 0xFF) != start[ii]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the hashes of the movies in the packages that Whirled starts with.
     */
    protected synchronized Set<String> ourMovies ()
        throws IOException
    {
        if (_ourMovies == null) {
            Set<String> movies = Sets.newHashSet();
            for (String type : new String[] { "avatar", "pet" }) {
                ZipInputStream zip = new ZipInputStream(new FileInputStream(
                    new File(ServerConfig.mediaDir, "static/" + type + "/easy-proto.zip")));
                try {
                    for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                        if (entry.getName().endsWith(".swf")) {
                            movies.add(hash(read(zip, MAX_SIZE)));
                        }
                    }
                } finally {
                    StreamUtil.close(zip);
                }
            }
            _ourMovies = movies;
        }
        return _ourMovies;
    }

    protected static String hash (byte[] data)
    {
        return Hashing.sha256().hashBytes(data).toString();
    }

    /**
     * Reads everything, or returns null if there's more than the maximum.
     */
    protected static byte[] read (InputStream in, int max)
        throws IOException
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count; (count = in.read(buffer)) > 0; ) {
            if (out.size() + count > max) {
                return null;
            }
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }

    protected static byte[] write (Map<String, byte[]> files)
        throws IOException
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(out);
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            // the program that opens these only reads files that aren't compressed
            byte[] data = file.getValue();
            CRC32 crc = new CRC32();
            crc.update(data);
            ZipEntry entry = new ZipEntry(file.getKey());
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(data.length);
            entry.setCrc(crc.getValue());
            zip.putNextEntry(entry);
            zip.write(data);
            zip.closeEntry();
        }
        zip.close();
        return out.toByteArray();
    }

    protected Set<String> _ourMovies;

    protected static final String SETTINGS = "_data.xml";
    protected static final int MAX_FILES = 20;
    protected static final int MAX_SIZE = 10 * 1024 * 1024;
}
