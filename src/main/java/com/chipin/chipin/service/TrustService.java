package com.chipin.chipin.service;

import com.chipin.chipin.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.chipin.chipin.dto.TrustView;
import com.chipin.chipin.model.TrustEvent;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.model.TrustLevel;
import com.chipin.chipin.model.TrustScore;
import com.chipin.chipin.repository.TrustEventRepository;
import com.chipin.chipin.repository.TrustScoreRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Feature 17: Trust Score and Tiers.
 *
 * The score is built only from recorded events. Other features report events here, and every
 * change is stored with a plain-language reason and the source record it came from.
 * tierOf(userId) is the one place other features read a member's level.
 */
@Service
public class TrustService {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private final TrustScoreRepository scoreRepository;
    private final TrustEventRepository eventRepository;
    private final TrustPolicy policy;
    private final Set<String> knownMembers;
    // Optional, so tests that build the service by hand still work. Spring fills it in.
    @Autowired(required = false)
    private AppUserRepository appUsers;

    public TrustService(TrustScoreRepository scoreRepository,
                        TrustEventRepository eventRepository,
                        TrustPolicy policy,
                        @Value("${chipin.group.members:Afifa,Mufliha,Musarrat,Sayma}") List<String> members) {
        this.scoreRepository = scoreRepository;
        this.eventRepository = eventRepository;
        this.policy = policy;
        this.knownMembers = new HashSet<>(members);
    }

    // ---------- Writing ----------

    // Records an event caused by another feature. The same source and type is counted once:
    // a second call returns the event that was already stored.
    @Transactional
    public TrustEvent recordEvent(String groupId, String userId, TrustEventType type, String detail,
                                  String sourceType, Long sourceId) {
        requireText(groupId, "Group is missing.");
        requireKnown(userId);
        if (type == null || type == TrustEventType.REVERSAL) {
            throw new IllegalArgumentException("Use reverseEvent to undo an event.");
        }
        String why = requireDetail(detail);
        requireText(sourceType, "Name the kind of record that caused this event.");
        if (sourceId == null) {
            throw new IllegalArgumentException("Name the record that caused this event.");
        }
        String source = sourceType.trim();
        return storeOnce(groupId, userId, type, type.getDefaultPoints(),
                type.getLabel() + ". " + why, source, sourceId,
                source + ":" + sourceId + ":" + type.name(), null);
    }

    // Undoes an earlier event by adding the opposite event. The original row stays.
    @Transactional
    public TrustEvent reverseEvent(Long eventId, String detail) {
        TrustEvent original = eventRepository.findById(eventId)
                .orElseThrow(() -> new IllegalArgumentException("Event not found."));
        if (original.getEventType() == TrustEventType.REVERSAL) {
            throw new IllegalArgumentException("A reversal cannot be reversed.");
        }
        String why = requireDetail(detail);
        return storeOnce(original.getGroupId(), original.getUserId(), TrustEventType.REVERSAL,
                -original.getPoints(),
                "Reversal of " + original.getEventType().getLabel() + " (event #" + eventId + "). " + why,
                "TRUST_EVENT", eventId, "REVERSAL:" + eventId, eventId);
    }
    // Feature 19: a reward whose points are chosen by the caller. The points are stored on the event,
    // so a later change to the setting never alters a reward already paid.
    @Transactional
    public TrustEvent recordWeightedEvent(String groupId, String userId, TrustEventType type, int points,
                                          String detail, String sourceType, Long sourceId) {
        requireText(groupId, "Group is missing.");
        requireKnown(userId);
        if (type != TrustEventType.WEEKLY_TREE_WINNER) {
            throw new IllegalArgumentException("Only the weekly tree winner reward takes a chosen point value.");
        }
        if (points <= 0 || points > 20) {
            throw new IllegalArgumentException("The reward must be between 1 and 20 points.");
        }
        String why = requireDetail(detail);
        requireText(sourceType, "Name the record for this reward.");
        if (sourceId == null) {
            throw new IllegalArgumentException("Name the record for this reward.");
        }
        String source = sourceType.trim();
        return storeOnce(groupId, userId, type, points, type.getLabel() + ". " + why, source, sourceId,
                source + ":" + sourceId + ":" + type.name(), null);
    }

    // ---------- Reading ----------

    // The member's current score: the stored total, clamped to 0..100.
    @Transactional(readOnly = true)
    public int scoreOf(String userId) {
        requireKnown(userId);
        return policy.clamp(rawOf(userId));
    }

    // Other features call this to find out a member's level. Limits must be read from here.
    @Transactional(readOnly = true)
    public TrustLevel tierOf(String userId) {
        return policy.levelFor(scoreOf(userId));
    }

    // True when the stored total equals START_SCORE plus the sum of all events.
    @Transactional(readOnly = true)
    public boolean isLedgerIntact(String userId) {
        requireKnown(userId);
        int total = TrustPolicy.START_SCORE;
        for (TrustEvent e : eventRepository.findByUserIdOrderByIdDesc(userId)) {
            total += e.getPoints();
        }
        return total == rawOf(userId);
    }

    @Transactional(readOnly = true)
    public TrustView buildView(String userId) {
        
        requireKnown(userId);
        int score = scoreOf(userId);
        TrustLevel level = policy.levelFor(score);

        List<TrustView.EventRow> rows = new ArrayList<>();
        for (TrustEvent e : eventRepository.findByUserIdOrderByIdDesc(userId)) {
            rows.add(new TrustView.EventRow(
                    e.getCreatedAt().format(WHEN),
                    e.getEventType().getLabel(),
                    e.getPoints() > 0 ? "+" + e.getPoints() : String.valueOf(e.getPoints()),
                    e.getPoints() > 0,
                    e.getPoints() < 0,
                    e.getReason(),
                    e.getSourceType().replace('_', ' ').toLowerCase() + " #" + e.getSourceId(),
                    e.getScoreAfter()));
        }

        return new TrustView(userId, score, level.getDisplayName(), level.getKey(),
                nextLevelText(score, level), isLedgerIntact(userId), rows,
                groupOverview(userId, knownMembers.stream().sorted().toList()));
    }

    @Transactional(readOnly = true)
    public TrustView buildView(String userId, List<String> members) {
        TrustView base = buildView(userId);
        return new TrustView(base.getUserId(), base.getScore(), base.getLevelName(), base.getLevelKey(),
                base.getNextLevelText(), base.isLedgerIntact(), base.getEvents(),
                groupOverview(userId, members));
    }
    
    // Everyone's score and level. This is the only trust data shown to every member.
    @Transactional(readOnly = true)
    public List<TrustView.MemberRow> groupOverview(String viewerId, List<String> members) {
        requireKnown(viewerId);
        List<TrustView.MemberRow> rows = new ArrayList<>();
        for (String m : members) {
            int score = scoreOf(m);
            TrustLevel level = policy.levelFor(score);
            rows.add(new TrustView.MemberRow(m, score, level.getDisplayName(), level.getKey(), m.equals(viewerId)));
        }
        return rows;
    }
    // ---------- Helpers ----------

    // Locks the member's score row first, then checks for a duplicate. Two identical events
    // therefore run one after the other, and the second finds the first already stored.
    private TrustEvent storeOnce(String groupId, String userId, TrustEventType type, int points,
                                 String reason, String sourceType, Long sourceId, String key,
                                 Long reversesEventId) {
        TrustScore score = lockedScore(groupId, userId);

        Optional<TrustEvent> existing = eventRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return existing.get();
        }

        int oldScore = policy.clamp(score.getRawTotal());
        int newRaw = score.getRawTotal() + points;
        int newScore = policy.clamp(newRaw);

        String fullReason = reason;
        if (points != 0 && oldScore == newScore) {
            fullReason += " Score unchanged at " + newScore + " (limit reached).";
        }

        LocalDateTime now = LocalDateTime.now();
        score.setRawTotal(newRaw);
        score.setUpdatedAt(now);
        scoreRepository.save(score);

        TrustEvent e = new TrustEvent();
        e.setUserId(userId);
        e.setGroupId(groupId);
        e.setEventType(type);
        e.setPoints(points);
        e.setReason(fullReason);
        e.setSourceType(sourceType);
        e.setSourceId(sourceId);
        e.setIdempotencyKey(key);
        e.setReversesEventId(reversesEventId);
        e.setRawTotalAfter(newRaw);
        e.setScoreAfter(newScore);
        e.setCreatedAt(now);
        return eventRepository.save(e);
    }

    private TrustScore lockedScore(String groupId, String userId) {
        return scoreRepository.findByUserIdForUpdate(userId).orElseGet(() -> {
            TrustScore s = new TrustScore();
            s.setUserId(userId);
            s.setGroupId(groupId);
            s.setRawTotal(TrustPolicy.START_SCORE);
            s.setUpdatedAt(LocalDateTime.now());
            return scoreRepository.save(s);
        });
    }

    private int rawOf(String userId) {
        return scoreRepository.findByUserId(userId)
                .map(TrustScore::getRawTotal)
                .orElse(TrustPolicy.START_SCORE);
    }

    private String nextLevelText(int score, TrustLevel level) {
        if (level == TrustLevel.HIGH_TRUST) {
            return "You are at the highest level.";
        }
        TrustLevel next = level == TrustLevel.NEW ? TrustLevel.TRUSTED : TrustLevel.HIGH_TRUST;
        int target = level == TrustLevel.NEW ? policy.trustedMin() : policy.highTrustMin();
        int needed = target - score;
        return needed + (needed == 1 ? " point" : " points") + " to reach " + next.getDisplayName() + ".";
    }

    private String requireDetail(String detail) {
        if (detail == null || detail.isBlank()) {
            throw new IllegalArgumentException("Explain why the score changed.");
        }
        return detail.trim();
    }

    private void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

        private void requireKnown(String userId) {
        boolean known = userId != null && (knownMembers.contains(userId)
                || (appUsers != null && appUsers.existsByDisplayNameIgnoreCase(userId)));
        if (!known) {
            throw new IllegalArgumentException("Unknown member: " + userId);
        }
    
    }
}