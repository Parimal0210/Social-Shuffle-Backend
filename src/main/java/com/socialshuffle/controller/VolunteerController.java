package com.socialshuffle.controller;

import com.socialshuffle.model.*;
import com.socialshuffle.repository.*;
import com.socialshuffle.service.EmailNotificationService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@RestController
@RequestMapping("/api/admin/volunteers")
@CrossOrigin(origins = "*")
public class VolunteerController {

    private final VolunteerRepository volunteerRepository;
    private final VolunteerApplicationRepository volunteerApplicationRepository;
    private final ParticipantRepository participantRepository;
    private final ShuffleEventRepository eventRepository;
    private final NotificationItemRepository notificationRepository;
    private final AuditLogRepository auditLogRepository;
    private final EmailNotificationService emailNotificationService;
    private final Executor mailTaskExecutor;

    public VolunteerController(VolunteerRepository volunteerRepository,
                               VolunteerApplicationRepository volunteerApplicationRepository,
                               ParticipantRepository participantRepository,
                               ShuffleEventRepository eventRepository,
                               NotificationItemRepository notificationRepository,
                               AuditLogRepository auditLogRepository,
                               EmailNotificationService emailNotificationService,
                               @Qualifier("mailTaskExecutor") Executor mailTaskExecutor) {
        this.volunteerRepository = volunteerRepository;
        this.volunteerApplicationRepository = volunteerApplicationRepository;
        this.participantRepository = participantRepository;
        this.eventRepository = eventRepository;
        this.notificationRepository = notificationRepository;
        this.auditLogRepository = auditLogRepository;
        this.emailNotificationService = emailNotificationService;
        this.mailTaskExecutor = mailTaskExecutor;
    }

    @GetMapping
    public List<Volunteer> getAllVolunteers() {
        syncAcceptedApplicationsIntoRoster();
        return volunteerRepository.findAllByOrderByNameAsc();
    }

    @PostMapping
    public ResponseEntity<?> createVolunteer(@RequestBody Volunteer req) {
        if (req == null || req.getName() == null || req.getName().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Volunteer name is required."));
        }

        String nowIso = Instant.now().toString();
        String today = LocalDate.now().toString();

        Volunteer vol = new Volunteer();
        vol.setId(req.getId() != null && !req.getId().trim().isEmpty()
                ? req.getId().trim()
                : "tvol-" + UUID.randomUUID().toString().substring(0, 8));
        vol.setName(req.getName().trim());
        vol.setEmail(req.getEmail() != null ? req.getEmail().trim().toLowerCase() : null);
        vol.setPhone(req.getPhone() != null ? req.getPhone().trim() : null);
        vol.setArea(req.getArea() != null && !req.getArea().trim().isEmpty() ? req.getArea().trim() : "Pune");
        vol.setCategory(req.getCategory());
        vol.setJoinedDate(req.getJoinedDate() != null && !req.getJoinedDate().trim().isEmpty() ? req.getJoinedDate().trim() : today);
        vol.setNotes(req.getNotes());
        vol.setStatus(req.getStatus() != null && !req.getStatus().trim().isEmpty() ? req.getStatus().trim() : "active");
        vol.setApplicationId(req.getApplicationId());
        vol.setVolunteeredEventIds(req.getVolunteeredEventIds());
        vol.setManualEventsCount(req.getManualEventsCount());
        vol.setFreeEventsUsed(req.getFreeEventsUsed());
        vol.setLastVolunteeredEventId(req.getLastVolunteeredEventId());
        vol.setLastVolunteeredEventTitle(req.getLastVolunteeredEventTitle());
        vol.setLastVolunteeredDate(req.getLastVolunteeredDate());
        vol.setCreatedAt(nowIso);
        vol.setUpdatedAt(nowIso);

        String resolvedParticipantId = req.getParticipantId();
        if (resolvedParticipantId == null || resolvedParticipantId.trim().isEmpty()) {
            resolvedParticipantId = matchParticipantId(vol.getEmail(), vol.getPhone());
        }
        vol.setParticipantId(resolvedParticipantId);

        Volunteer saved = volunteerRepository.save(vol);
        auditLogRepository.save(new AuditLog(
                "log-" + UUID.randomUUID().toString().substring(0, 8),
                "Admin Organizer",
                "Volunteer Added",
                saved.getName(),
                "Added volunteer (" + saved.getCategory() + ", joined " + saved.getJoinedDate() + ")",
                nowIso
        ));
        return ResponseEntity.ok(saved);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Volunteer> updateVolunteer(@PathVariable String id, @RequestBody Volunteer updates) {
        return volunteerRepository.findById(id).map(existing -> {
            if (updates.getName() != null && !updates.getName().trim().isEmpty()) existing.setName(updates.getName().trim());
            if (updates.getEmail() != null) existing.setEmail(updates.getEmail().trim().toLowerCase());
            if (updates.getPhone() != null) existing.setPhone(updates.getPhone().trim());
            if (updates.getArea() != null) existing.setArea(updates.getArea().trim());
            if (updates.getCategory() != null) existing.setCategory(updates.getCategory());
            if (updates.getJoinedDate() != null) existing.setJoinedDate(updates.getJoinedDate());
            if (updates.getNotes() != null) existing.setNotes(updates.getNotes());
            if (updates.getStatus() != null) existing.setStatus(updates.getStatus());
            if (updates.getParticipantId() != null) existing.setParticipantId(updates.getParticipantId());
            if (updates.getVolunteeredEventIds() != null) existing.setVolunteeredEventIds(updates.getVolunteeredEventIds());
            existing.setManualEventsCount(updates.getManualEventsCount());
            existing.setFreeEventsUsed(updates.getFreeEventsUsed());
            if (updates.getLastVolunteeredEventId() != null) existing.setLastVolunteeredEventId(updates.getLastVolunteeredEventId());
            if (updates.getLastVolunteeredEventTitle() != null) existing.setLastVolunteeredEventTitle(updates.getLastVolunteeredEventTitle());
            if (updates.getLastVolunteeredDate() != null) existing.setLastVolunteeredDate(updates.getLastVolunteeredDate());
            existing.setUpdatedAt(Instant.now().toString());
            return ResponseEntity.ok(volunteerRepository.save(existing));
        }).orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/quota")
    public ResponseEntity<Volunteer> adjustQuota(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return volunteerRepository.findById(id).map(existing -> {
            int linkedCount = existing.getVolunteeredEventIds() != null ? existing.getVolunteeredEventIds().size() : 0;
            if (body.get("eventsDelta") instanceof Number n) {
                int nextManual = existing.getManualEventsCount() + n.intValue();
                if (linkedCount + nextManual < 0) {
                    nextManual = -linkedCount;
                }
                existing.setManualEventsCount(nextManual);
            }
            if (body.get("manualEventsCount") instanceof Number n) {
                int nextManual = n.intValue();
                if (linkedCount + nextManual < 0) {
                    nextManual = -linkedCount;
                }
                existing.setManualEventsCount(nextManual);
            }
            if (body.get("usedDelta") instanceof Number n) {
                existing.setFreeEventsUsed(Math.max(0, existing.getFreeEventsUsed() + n.intValue()));
            }
            if (body.get("freeEventsUsed") instanceof Number n) {
                existing.setFreeEventsUsed(Math.max(0, n.intValue()));
            }
            if (body.get("lastVolunteeredEventTitle") instanceof String title) {
                existing.setLastVolunteeredEventTitle(title);
            }
            if (body.get("lastVolunteeredDate") instanceof String d) {
                existing.setLastVolunteeredDate(d);
            }
            existing.setUpdatedAt(Instant.now().toString());
            return ResponseEntity.ok(volunteerRepository.save(existing));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @CacheEvict(value = {"events"}, allEntries = true)
    public ResponseEntity<?> deleteVolunteer(@PathVariable String id) {
        Optional<Volunteer> opt = volunteerRepository.findById(id);
        if (opt.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("success", false, "message", "Volunteer not found"));
        }
        Volunteer target = opt.get();

        // Remove this volunteer from any events.assignedVolunteerIds
        List<ShuffleEvent> allEvents = eventRepository.findAll();
        List<ShuffleEvent> modifiedEvents = new ArrayList<>();
        for (ShuffleEvent ev : allEvents) {
            List<String> assigned = ev.getAssignedVolunteerIds();
            if (assigned != null && assigned.contains(id)) {
                List<String> updated = new ArrayList<>(assigned);
                updated.removeIf(id::equals);
                ev.setAssignedVolunteerIds(updated);
                ev.setUpdatedAt(Instant.now().toString());
                modifiedEvents.add(ev);
            }
        }
        if (!modifiedEvents.isEmpty()) {
            eventRepository.saveAll(modifiedEvents);
        }

        volunteerRepository.deleteById(id);
        auditLogRepository.save(new AuditLog(
                "log-" + UUID.randomUUID().toString().substring(0, 8),
                "Admin Organizer",
                "Volunteer Removed",
                target.getName(),
                "Removed volunteer from active volunteer roster",
                Instant.now().toString()
        ));

        return ResponseEntity.ok(Map.of("success", true, "id", id, "message", "Volunteer removed."));
    }

    public static class EmailAllVolunteersRequest {
        private String mode; // "meetup_invite" | "event_call"
        private String place;
        private String dateTime;
        private String eventId;
        private String customMessage;

        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public String getPlace() { return place; }
        public void setPlace(String place) { this.place = place; }
        public String getDateTime() { return dateTime; }
        public void setDateTime(String dateTime) { this.dateTime = dateTime; }
        public String getEventId() { return eventId; }
        public void setEventId(String eventId) { this.eventId = eventId; }
        public String getCustomMessage() { return customMessage; }
        public void setCustomMessage(String customMessage) { this.customMessage = customMessage; }
    }

    @PostMapping("/email-all")
    public ResponseEntity<?> emailAllVolunteers(@RequestBody EmailAllVolunteersRequest req) {
        if (req == null || req.getMode() == null || req.getMode().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Email mode is required."));
        }
        String mode = req.getMode().trim().toLowerCase();

        ShuffleEvent targetEvent = null;
        if ("meetup_invite".equals(mode)) {
            if (req.getPlace() == null || req.getPlace().trim().isEmpty()
                    || req.getDateTime() == null || req.getDateTime().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Meetup place and date/time are required."));
            }
        } else if ("event_call".equals(mode)) {
            if (req.getEventId() == null || req.getEventId().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Please select an upcoming event."));
            }
            targetEvent = eventRepository.findById(req.getEventId().trim()).orElse(null);
            if (targetEvent == null) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Selected upcoming event not found."));
            }
        } else {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Unsupported email mode: " + mode));
        }

        syncAcceptedApplicationsIntoRoster();
        List<Volunteer> targets = volunteerRepository.findAllByOrderByNameAsc().stream()
                .filter(v -> !"inactive".equalsIgnoreCase(v.getStatus()) && !"removed".equalsIgnoreCase(v.getStatus()))
                .filter(v -> v.getEmail() != null && v.getEmail().contains("@"))
                .toList();

        if (targets.isEmpty()) {
            return ResponseEntity.ok(Map.of(
                    "success", false,
                    "totalRecipients", 0,
                    "emailSentCount", 0,
                    "failedCount", 0,
                    "recipients", Collections.emptyList(),
                    "message", "No active volunteers with valid email addresses found."
            ));
        }

        final ShuffleEvent resolvedEvent = targetEvent;
        final String nowIso = Instant.now().toString();
        final String customMessage = req.getCustomMessage() != null ? req.getCustomMessage().trim() : "";

        record SendOutcome(NotificationItem notification, Map<String, Object> summary, boolean sent) {}

        List<CompletableFuture<SendOutcome>> futures = targets.stream()
                .map(vol -> CompletableFuture.supplyAsync(() -> {
                    boolean sent = "meetup_invite".equals(mode)
                            ? emailNotificationService.sendVolunteerMeetupInviteEmail(
                                    vol.getEmail(), vol.getName(), req.getPlace().trim(), req.getDateTime().trim(), customMessage)
                            : emailNotificationService.sendVolunteerEventCallEmail(
                                    vol.getEmail(), vol.getName(), resolvedEvent, customMessage);

                    String title = "meetup_invite".equals(mode)
                            ? ("Volunteers Meetup RSVP: " + req.getDateTime().trim())
                            : ("Volunteer Call: " + (resolvedEvent != null ? resolvedEvent.getTitle() : "Event"));
                    String msg = "meetup_invite".equals(mode)
                            ? ("Volunteers meetup at " + req.getPlace().trim() + " on " + req.getDateTime().trim())
                            : ("Requested volunteer availability for " + (resolvedEvent != null ? resolvedEvent.getTitle() : "upcoming event"));

                    NotificationItem item = new NotificationItem(
                            "notif-" + UUID.randomUUID().toString().substring(0, 8),
                            title,
                            msg,
                            "community",
                            nowIso,
                            false
                    );
                    item.setCreatedAt(nowIso);
                    item.setRecipientEmail(vol.getEmail());
                    item.setRecipientPhone(vol.getPhone());
                    if (resolvedEvent != null) item.setEventId(resolvedEvent.getId());
                    item.setDeliveryStatus(sent ? "Sent" : "Failed");

                    Map<String, Object> summary = new LinkedHashMap<>();
                    summary.put("volunteerId", vol.getId());
                    summary.put("name", vol.getName());
                    summary.put("email", vol.getEmail());
                    summary.put("category", vol.getCategory());
                    summary.put("emailSent", sent);

                    return new SendOutcome(item, summary, sent);
                }, mailTaskExecutor))
                .toList();

        List<SendOutcome> outcomes = futures.stream().map(CompletableFuture::join).toList();
        List<NotificationItem> notifItems = new ArrayList<>();
        List<Map<String, Object>> recipients = new ArrayList<>();
        int sentCount = 0;
        for (SendOutcome o : outcomes) {
            notifItems.add(o.notification());
            recipients.add(o.summary());
            if (o.sent()) sentCount++;
        }
        notificationRepository.saveAll(notifItems);

        String auditTarget = "meetup_invite".equals(mode)
                ? ("Volunteers Meetup (" + req.getPlace().trim() + ")")
                : ("Volunteer Call: " + (resolvedEvent != null ? resolvedEvent.getTitle() : "Event"));
        auditLogRepository.save(new AuditLog(
                "log-" + UUID.randomUUID().toString().substring(0, 8),
                "Admin Organizer",
                "Volunteer Email Dispatch",
                auditTarget,
                "Dispatched email to " + sentCount + "/" + targets.size() + " active volunteers.",
                nowIso
        ));

        return ResponseEntity.ok(Map.of(
                "success", sentCount > 0,
                "totalRecipients", targets.size(),
                "emailSentCount", sentCount,
                "failedCount", targets.size() - sentCount,
                "recipients", recipients,
                "message", "Sent email to " + sentCount + "/" + targets.size() + " volunteers."
        ));
    }

    private void syncAcceptedApplicationsIntoRoster() {
        List<VolunteerApplication> accepted = volunteerApplicationRepository.findByStatusIgnoreCase("Accepted");
        if (accepted.isEmpty()) return;
        String nowIso = Instant.now().toString();
        String today = LocalDate.now().toString();
        for (VolunteerApplication app : accepted) {
            boolean exists = volunteerRepository.findByApplicationId(app.getId()).isPresent()
                    || (app.getEmail() != null && !app.getEmail().isBlank() && volunteerRepository.findByEmailIgnoreCase(app.getEmail().trim()).isPresent());
            if (!exists) {
                Volunteer v = new Volunteer();
                v.setId("tvol-" + app.getId());
                v.setName(app.getName());
                v.setEmail(app.getEmail() != null ? app.getEmail().trim().toLowerCase() : null);
                v.setPhone(app.getPhone());
                v.setArea(app.getArea() != null && !app.getArea().isBlank() ? app.getArea() : "Pune");
                v.setCategory(mapApplicationCategory(app.getPreferredResponsibilities()));
                v.setJoinedDate(app.getSubmittedAt() != null && app.getSubmittedAt().length() >= 10
                        ? app.getSubmittedAt().substring(0, 10)
                        : today);
                v.setNotes(app.getSkills());
                v.setStatus("active");
                v.setApplicationId(app.getId());
                v.setParticipantId(matchParticipantId(app.getEmail(), app.getPhone()));
                v.setCreatedAt(nowIso);
                v.setUpdatedAt(nowIso);
                volunteerRepository.save(v);
            }
        }
    }

    private String mapApplicationCategory(List<String> responsibilities) {
        if (responsibilities == null || responsibilities.isEmpty()) return "Game Master";
        String joined = String.join(" ", responsibilities).toLowerCase();
        if (joined.contains("explainer") || joined.contains("teacher") || joined.contains("game master")) return "Game Master";
        if (joined.contains("content") || joined.contains("photo") || joined.contains("shoot")) return "Content Shooting";
        if (joined.contains("manage") || joined.contains("coord")) return "Management";
        if (joined.contains("welcome") || joined.contains("desk")) return "Welcome Desk";
        return "Game Master";
    }

    private String matchParticipantId(String email, String phone) {
        if (email != null && !email.trim().isEmpty()) {
            Optional<Participant> p = participantRepository.findByEmailIgnoreCase(email.trim());
            if (p.isPresent()) return p.get().getId();
        }
        String digits = phone != null ? phone.replaceAll("[^0-9]", "") : "";
        if (digits.length() >= 10) {
            String tail = digits.substring(digits.length() - 10);
            for (Participant p : participantRepository.findAll()) {
                String pDigits = p.getPhone() != null ? p.getPhone().replaceAll("[^0-9]", "") : "";
                if (pDigits.length() >= 10 && pDigits.endsWith(tail)) {
                    return p.getId();
                }
            }
        }
        return null;
    }
}
