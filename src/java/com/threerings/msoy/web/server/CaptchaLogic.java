//
// $Id$

package com.threerings.msoy.web.server;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import com.google.common.collect.ImmutableMap;
import com.google.inject.Singleton;

/**
 * Makes and checks captchas: pictures of distorted letters, to keep out programs that sign up by
 * the thousand. This needs no outside service. The letters are drawn from the shapes below, rather
 * than a font, as servers often have no fonts.
 *
 * To protect something else with a captcha: the browser gets one from {@link CaptchaServlet} (GWT
 * pages can use client.util.CaptchaPanel) and sends its id along with what the user typed, which
 * the server passes to {@link #verify}.
 */
@Singleton
public class CaptchaLogic
{
    /** A captcha that somebody has yet to answer. */
    public static class Captcha
    {
        /** Identifies this captcha. */
        public final String id;

        /** The picture, a PNG. */
        public final byte[] image;

        protected Captcha (String id, byte[] image)
        {
            this.id = id;
            this.image = image;
        }
    }

    /**
     * Makes a new captcha.
     */
    public Captcha create ()
        throws IOException
    {
        StringBuilder text = new StringBuilder();
        for (int ii = 0; ii < LENGTH; ii++) {
            text.append(LETTERS.charAt(_random.nextInt(LETTERS.length())));
        }
        byte[] image = draw(text.toString());
        String id = new BigInteger(130, _random).toString(32);
        synchronized (_pending) {
            _pending.put(id, new Pending(text.toString(), System.currentTimeMillis() + LIFETIME));
        }
        return new Captcha(id, image);
    }

    /**
     * Returns whether this is the right answer to the captcha with this id. Every captcha can be
     * tried only once; after that, right or wrong, the user needs a new one.
     */
    public boolean verify (String id, String answer)
    {
        if (id == null || answer == null) {
            return false;
        }
        Pending pending;
        synchronized (_pending) {
            pending = _pending.remove(id);
        }
        return pending != null && System.currentTimeMillis() < pending.expires &&
            pending.text.equalsIgnoreCase(answer.replaceAll("\\s", ""));
    }

    protected byte[] draw (String text)
        throws IOException
    {
        // line up the letters, each at its own size and angle
        Path2D.Double word = new Path2D.Double();
        double x = 0;
        for (char letter : text.toCharArray()) {
            double height = between(38, 48), width = height * between(0.6, 0.75);
            AffineTransform place = new AffineTransform();
            place.translate(x + width/2, HEIGHT/2 + between(-7, 7));
            place.rotate(between(-0.3, 0.3));
            place.scale(width, height);
            place.translate(-0.5, -0.5);
            word.append(SHAPES.get(letter).getPathIterator(place), false);
            x += width + between(9, 14);
        }
        Path2D.Double centered = new Path2D.Double();
        centered.append(word.getPathIterator(AffineTransform.getTranslateInstance(
            (WIDTH - word.getBounds2D().getWidth()) / 2 - word.getBounds2D().getX(), 0)), false);

        // some lines through the letters make it hard to tell where one ends and the next starts
        Path2D.Double lines = new Path2D.Double();
        for (int ii = 0; ii < 3; ii++) {
            lines.moveTo(between(0, 25), between(20, HEIGHT - 20));
            lines.curveTo(WIDTH * 0.35, between(0, HEIGHT), WIDTH * 0.65, between(0, HEIGHT),
                WIDTH - between(0, 25), between(20, HEIGHT - 20));
        }

        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D gfx = image.createGraphics();
        try {
            gfx.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            gfx.setColor(Color.WHITE);
            gfx.fillRect(0, 0, WIDTH, HEIGHT);
            gfx.setColor(new Color(0x1D4E6E));
            double[] wave = new double[] {
                between(3, 6), between(14, 20), between(0, 6), between(5, 8), between(28, 40),
                between(0, 6) };
            gfx.setStroke(new BasicStroke(
                4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            gfx.draw(warp(centered, wave));
            gfx.setStroke(new BasicStroke(2f));
            gfx.draw(lines);
            for (int ii = 0; ii < 250; ii++) {
                gfx.fillRect(_random.nextInt(WIDTH), _random.nextInt(HEIGHT), 2, 2);
            }
        } finally {
            gfx.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /**
     * Makes waves in a shape.
     */
    protected static Path2D warp (Path2D shape, double[] wave)
    {
        Path2D.Double warped = new Path2D.Double();
        double[] to = new double[6];
        double fromX = 0, fromY = 0;
        for (PathIterator iter = shape.getPathIterator(null, 0.3); !iter.isDone(); iter.next()) {
            boolean move = (iter.currentSegment(to) == PathIterator.SEG_MOVETO);
            // cut straight lines into small steps, so that they can bend
            int steps = move ? 1 : 1 + (int)(Math.hypot(to[0] - fromX, to[1] - fromY) / 3);
            for (int ii = 1; ii <= steps; ii++) {
                double x = fromX + (to[0] - fromX) * ii / steps;
                double y = fromY + (to[1] - fromY) * ii / steps;
                double wx = x + wave[0] * Math.sin(y / wave[1] + wave[2]);
                double wy = y + wave[3] * Math.sin(x / wave[4] + wave[5]);
                if (move) {
                    warped.moveTo(wx, wy);
                } else {
                    warped.lineTo(wx, wy);
                }
            }
            fromX = to[0];
            fromY = to[1];
        }
        return warped;
    }

    protected double between (double low, double high)
    {
        return low + _random.nextDouble() * (high - low);
    }

    /**
     * Turns a description like "M 0 0 L 1 1" into a shape. The letters mean the same as in SVG.
     */
    protected static Path2D shape (String description)
    {
        Path2D.Double path = new Path2D.Double();
        String[] parts = description.split(" ");
        for (int ii = 0; ii < parts.length; ) {
            char what = parts[ii++].charAt(0);
            double[] at = new double[what == 'C' ? 6 : 2];
            for (int nn = 0; nn < at.length; nn++) {
                at[nn] = Double.parseDouble(parts[ii++]);
            }
            switch (what) {
            case 'M': path.moveTo(at[0], at[1]); break;
            case 'L': path.lineTo(at[0], at[1]); break;
            case 'C': path.curveTo(at[0], at[1], at[2], at[3], at[4], at[5]); break;
            default: throw new IllegalArgumentException(description);
            }
        }
        return path;
    }

    /** What we need to remember about a captcha. */
    protected static class Pending
    {
        public final String text;
        public final long expires;

        public Pending (String text, long expires)
        {
            this.text = text;
            this.expires = expires;
        }
    }

    protected final SecureRandom _random = new SecureRandom();

    /** The captchas that weren't answered yet, by id. Forgets the oldest if there are too many. */
    protected final Map<String, Pending> _pending = new LinkedHashMap<String, Pending>() {
        @Override protected boolean removeEldestEntry (Map.Entry<String, Pending> eldest) {
            return size() > MAX_PENDING || eldest.getValue().expires < System.currentTimeMillis();
        }
    };

    protected static final int WIDTH = 300, HEIGHT = 100;
    protected static final int LENGTH = 6;
    protected static final long LIFETIME = 15 * 60 * 1000L;
    protected static final int MAX_PENDING = 20000;

    /** Letters and numbers that don't look alike, even when they're distorted. */
    protected static final Map<Character, Path2D> SHAPES =
        ImmutableMap.<Character, Path2D>builder()
        .put('A', shape("M 0 1 L 0.5 0 L 1 1 M 0.2 0.62 L 0.8 0.62"))
        .put('C', shape("M 0.95 0.18 C 0.6 -0.15 0 0 0 0.5 C 0 1 0.6 1.15 0.95 0.82"))
        .put('E', shape("M 0.9 0 L 0 0 L 0 1 L 0.9 1 M 0 0.5 L 0.7 0.5"))
        .put('H', shape("M 0.05 0 L 0.05 1 M 0.95 0 L 0.95 1 M 0.05 0.5 L 0.95 0.5"))
        .put('K', shape("M 0.05 0 L 0.05 1 M 0.9 0 L 0.05 0.6 M 0.35 0.4 L 0.95 1"))
        .put('L', shape("M 0.05 0 L 0.05 1 L 0.85 1"))
        .put('M', shape("M 0 1 L 0 0 L 0.5 0.6 L 1 0 L 1 1"))
        .put('N', shape("M 0.05 1 L 0.05 0 L 0.95 1 L 0.95 0"))
        .put('P', shape("M 0.05 1 L 0.05 0 L 0.4 0 C 1.1 0 1.1 0.55 0.4 0.55 L 0.05 0.55"))
        .put('R', shape("M 0.05 1 L 0.05 0 L 0.4 0 C 1.1 0 1.1 0.5 0.4 0.5 L 0.05 0.5 " +
                        "M 0.45 0.5 L 0.95 1"))
        .put('T', shape("M 0 0 L 1 0 M 0.5 0 L 0.5 1"))
        .put('U', shape("M 0.05 0 L 0.05 0.6 C 0.05 1.13 0.95 1.13 0.95 0.6 L 0.95 0"))
        .put('W', shape("M 0 0 L 0.25 1 L 0.5 0.3 L 0.75 1 L 1 0"))
        .put('X', shape("M 0.05 0 L 0.95 1 M 0.95 0 L 0.05 1"))
        .put('Y', shape("M 0 0 L 0.5 0.5 L 1 0 M 0.5 0.5 L 0.5 1"))
        .put('3', shape("M 0.05 0.12 C 0.4 -0.12 0.9 0 0.85 0.27 C 0.82 0.47 0.5 0.48 0.35 0.48 " +
                        "C 0.7 0.48 1 0.55 0.95 0.77 C 0.9 1.1 0.3 1.1 0 0.85"))
        .put('4', shape("M 0.7 1 L 0.7 0 L 0 0.68 L 1 0.68"))
        .put('7', shape("M 0 0 L 0.95 0 L 0.35 1"))
        .build();

    protected static final String LETTERS;
    static {
        StringBuilder letters = new StringBuilder();
        for (char letter : SHAPES.keySet()) {
            letters.append(letter);
        }
        LETTERS = letters.toString();
    }
}
