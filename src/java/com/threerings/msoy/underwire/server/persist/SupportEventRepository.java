//
// $Id$

package com.threerings.msoy.underwire.server.persist;

import java.util.List;
import java.util.Set;

import com.google.common.collect.Lists;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import com.samskivert.depot.DepotRepository;
import com.samskivert.depot.PersistenceContext;
import com.samskivert.depot.PersistentRecord;
import com.samskivert.depot.clause.Limit;
import com.samskivert.depot.clause.OrderBy;
import com.samskivert.depot.clause.QueryClause;
import com.samskivert.depot.clause.Where;

import com.threerings.presents.annotation.BlockingThread;

import com.threerings.msoy.underwire.gwt.SupportEvent;

/**
 * Stores complaints, support requests and notes.
 */
@Singleton @BlockingThread
public class SupportEventRepository extends DepotRepository
{
    @Inject public SupportEventRepository (PersistenceContext ctx)
    {
        super(ctx);
    }

    /**
     * Stores a new event.
     */
    public void insertEvent (SupportEventRecord event)
    {
        event.prepare();
        insert(event);
    }

    /**
     * Loads events, newest first.
     */
    public List<SupportEventRecord> loadEvents (boolean openOnly, int offset, int count)
    {
        List<QueryClause> clauses = Lists.newArrayList();
        if (openOnly) {
            clauses.add(new Where(SupportEventRecord.STATUS, SupportEvent.OPEN));
        }
        clauses.add(OrderBy.descending(SupportEventRecord.EVENT_ID));
        clauses.add(new Limit(offset, count));
        return findAll(SupportEventRecord.class, clauses);
    }

    /**
     * Updates the status of an event.
     */
    public void updateStatus (int eventId, int status)
    {
        updatePartial(SupportEventRecord.getKey(eventId), SupportEventRecord.STATUS, status);
    }

    @Override // from DepotRepository
    protected void getManagedRecords (Set<Class<? extends PersistentRecord>> classes)
    {
        classes.add(SupportEventRecord.class);
    }
}
