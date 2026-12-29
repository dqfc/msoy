//
// $Id$

package com.threerings.msoy.underwire.server.persist;

import java.sql.Timestamp;
import java.util.Date;

import com.samskivert.util.StringUtil;

import com.samskivert.depot.Key;
import com.samskivert.depot.PersistentRecord;
import com.samskivert.depot.annotation.Column;
import com.samskivert.depot.annotation.Entity;
import com.samskivert.depot.annotation.GeneratedValue;
import com.samskivert.depot.annotation.GenerationType;
import com.samskivert.depot.annotation.Id;
import com.samskivert.depot.annotation.Index;
import com.samskivert.depot.expression.ColumnExp;

import com.threerings.msoy.underwire.gwt.SupportEvent;

/**
 * Contains a complaint, support request or note.
 */
@Entity
public class SupportEventRecord extends PersistentRecord
{
    // AUTO-GENERATED: FIELDS START
    public static final Class<SupportEventRecord> _R = SupportEventRecord.class;
    public static final ColumnExp<Integer> EVENT_ID = colexp(_R, "eventId");
    public static final ColumnExp<Timestamp> ENTERED = colexp(_R, "entered");
    public static final ColumnExp<Integer> STATUS = colexp(_R, "status");
    public static final ColumnExp<String> SOURCE = colexp(_R, "source");
    public static final ColumnExp<String> SOURCE_HANDLE = colexp(_R, "sourceHandle");
    public static final ColumnExp<String> TARGET = colexp(_R, "target");
    public static final ColumnExp<String> TARGET_HANDLE = colexp(_R, "targetHandle");
    public static final ColumnExp<String> SUBJECT = colexp(_R, "subject");
    public static final ColumnExp<String> CHAT_HISTORY = colexp(_R, "chatHistory");
    public static final ColumnExp<String> LINK = colexp(_R, "link");
    // AUTO-GENERATED: FIELDS END

    /** Increment this value if you modify the definition of this persistent object in a way that
     * will result in a change to its SQL counterpart. */
    public static final int SCHEMA_VERSION = 1;

    /** The unique id of this event. */
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    public int eventId;

    /** When this event was filed. */
    public Timestamp entered;

    /** See {@link SupportEvent#status}. */
    @Index(name="ixStatus")
    public int status;

    /** The member id or email address of the person that filed this event. */
    public String source = "";

    /** The display name of the person that filed this event. */
    public String sourceHandle = "";

    /** The member id of the person about whom this event was filed. */
    @Column(nullable=true)
    public String target;

    /** The display name of the person about whom this event was filed. */
    @Column(nullable=true)
    public String targetHandle;

    /** A one line summary. */
    public String subject = "";

    /** The body of the request, or related chat history. */
    @Column(length=SupportEvent.MAX_BODY_LENGTH)
    public String chatHistory = "";

    /** A link to the thing being reported. */
    @Column(nullable=true, length=1024)
    public String link;

    /**
     * Fills in defaults and makes sure that everything fits into its database column.
     */
    public void prepare ()
    {
        if (entered == null) {
            entered = new Timestamp(System.currentTimeMillis());
        }
        source = fit(source, 255);
        sourceHandle = fit(sourceHandle, 255);
        target = (target == null) ? null : fit(target, 255);
        targetHandle = (targetHandle == null) ? null : fit(targetHandle, 255);
        subject = fit(subject, 255);
        chatHistory = fit(chatHistory, SupportEvent.MAX_BODY_LENGTH);
        link = (link == null) ? null : fit(link, 1024);
    }

    /**
     * Creates the runtime version of this record.
     */
    public SupportEvent toEvent ()
    {
        SupportEvent event = new SupportEvent();
        event.eventId = eventId;
        event.entered = new Date(entered.getTime());
        event.status = status;
        event.source = source;
        event.sourceHandle = sourceHandle;
        event.target = target;
        event.targetHandle = targetHandle;
        event.subject = subject;
        event.chatHistory = chatHistory;
        event.link = link;
        return event;
    }

    protected static String fit (String value, int length)
    {
        return StringUtil.truncate(StringUtil.deNull(value), length);
    }

    // AUTO-GENERATED: METHODS START
    /**
     * Create and return a primary {@link Key} to identify a {@link SupportEventRecord}
     * with the supplied key values.
     */
    public static Key<SupportEventRecord> getKey (int eventId)
    {
        return newKey(_R, eventId);
    }

    /** Register the key fields in an order matching the getKey() factory. */
    static { registerKeyFields(EVENT_ID); }
    // AUTO-GENERATED: METHODS END
}
