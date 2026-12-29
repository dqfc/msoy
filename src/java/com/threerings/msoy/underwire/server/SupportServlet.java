//
// $Id$

package com.threerings.msoy.underwire.server;

import java.sql.Timestamp;
import java.util.List;

import com.google.common.collect.Lists;
import com.google.inject.Inject;

import com.samskivert.util.StringUtil;

import com.threerings.web.gwt.ServiceException;

import com.threerings.msoy.data.MsoyAuthCodes;
import com.threerings.msoy.server.MemberNodeActions;
import com.threerings.msoy.server.persist.MemberRecord;
import com.threerings.msoy.underwire.gwt.SupportEvent;
import com.threerings.msoy.underwire.gwt.SupportService;
import com.threerings.msoy.underwire.server.persist.SupportEventRecord;
import com.threerings.msoy.underwire.server.persist.SupportEventRepository;
import com.threerings.msoy.web.gwt.ServiceCodes;
import com.threerings.msoy.web.server.MsoyServiceServlet;

import static com.threerings.msoy.Log.log;

/**
 * Provides the server implementation of {@link SupportService}.
 */
public class SupportServlet extends MsoyServiceServlet
    implements SupportService
{
    // from interface SupportService
    public void fileRequest (String email, String subject, String message)
        throws ServiceException
    {
        if (StringUtil.isBlank(subject) || StringUtil.isBlank(message)) {
            throw new ServiceException(ServiceCodes.E_INTERNAL_ERROR);
        }

        SupportEventRecord event = new SupportEventRecord();
        MemberRecord mrec = getAuthedUser();
        if (mrec != null) {
            event.source = String.valueOf(mrec.memberId);
            event.sourceHandle = mrec.name;
        } else {
            event.source = StringUtil.deNull(email);
            event.sourceHandle = "Guest";
        }
        event.status = SupportEvent.OPEN;
        event.subject = StringUtil.truncate(subject, MAX_SUBJECT_LENGTH);
        event.chatHistory = StringUtil.truncate(message, MAX_MESSAGE_LENGTH);
        _eventRepo.insertEvent(event);
    }

    // from interface SupportService
    public List<SupportEvent> loadEvents (boolean openOnly, int offset, int count)
        throws ServiceException
    {
        requireSupportUser();
        List<SupportEvent> events = Lists.newArrayList();
        for (SupportEventRecord event : _eventRepo.loadEvents(
                 openOnly, Math.max(0, offset), Math.max(1, Math.min(count, MAX_EVENTS)))) {
            events.add(event.toEvent());
        }
        return events;
    }

    // from interface SupportService
    public void resolveEvent (int eventId)
        throws ServiceException
    {
        requireSupportUser();
        _eventRepo.updateStatus(eventId, SupportEvent.RESOLVED_CLOSED);
    }

    // from interface SupportService
    public void warnMember (int memberId, String warning, int banDays)
        throws ServiceException
    {
        MemberRecord caller = requireSupportUser();
        MemberRecord target = _memberRepo.loadMember(memberId);
        if (target == null || StringUtil.isBlank(warning)) {
            throw new ServiceException(ServiceCodes.E_INTERNAL_ERROR);
        }
        // only admins may discipline support staff
        if (target.isSupport() && !caller.isAdmin()) {
            throw new ServiceException(MsoyAuthCodes.ACCESS_DENIED);
        }

        if (banDays > 0) {
            Timestamp expires = new Timestamp(
                System.currentTimeMillis() + Math.min(banDays, MAX_BAN_DAYS) * DAY);
            _memberRepo.tempBanMember(memberId, expires, warning);
            // log them out of everywhere they are currently logged in
            MemberNodeActions.bootMember(memberId);
            _mhelper.clearSessionToken(memberId);
            _memberRepo.clearSession(memberId);
        } else {
            _memberRepo.updateMemberWarning(memberId, warning);
        }

        log.info("Member warned", "by", caller.who(), "target", target.who(), "days", banDays);
        _supportLogic.addNote(caller.getName(), memberId,
            (banDays > 0) ? ("Banned for " + banDays + " days") : "Warned", warning, null);
    }

    @Inject protected SupportEventRepository _eventRepo;
    @Inject protected SupportLogic _supportLogic;

    protected static final int MAX_EVENTS = 100;
    protected static final int MAX_BAN_DAYS = 3650;
    protected static final long DAY = 24 * 60 * 60 * 1000L;
}
