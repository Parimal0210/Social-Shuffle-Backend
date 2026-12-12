package com.socialshuffle.controller;

import com.socialshuffle.model.NotificationItem;
import com.socialshuffle.model.ShuffleEvent;
import com.socialshuffle.model.Volunteer;
import com.socialshuffle.repository.NotificationItemRepository;
import com.socialshuffle.repository.ShuffleEventRepository;
import com.socialshuffle.repository.VolunteerRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/events")
@CrossOrigin(origins = "*")
public class EventController {

    private final ShuffleEventRepository eventRepository;
    private final VolunteerRepository volunteerRepository;
    private final NotificationController notificationController;
    private final NotificationItemRepository notificationRepository;

    public EventController(ShuffleEventRepository eventRepository,
                           VolunteerRepository volunteerRepository,
                           NotificationController notificationController,
                           NotificationItemRepository notificationRepository) {
        this.eventRepository = eventRepository;
        this.volunteerRepository = volunteerRepository;
        this.notificationController = notificationController;
        this.notificationRepository = notificationRepository;
    }

    private boolean isPublishedStatus(String status) {
        if (status == null || status.trim().isEmpty()) return true;
        String s = status.trim().toLowerCase();
        return "upcoming".equals(s) || "active".equals(s) || "published".equals(s);
    }

    private void publishNewEventNotification(ShuffleEvent event) {
        if (event == null || event.getId() == null || !isPublishedStatus(event.getStatus())) return;
        String notifId = "notif-pub-evt-" + event.getId();
        if (notificationRepository.existsById(notifId)) return;

        String now = Instant.now().toString();
        String eventTitle = event.getTitle() != null && !event.getTitle().isBlank() ? event.getTitle().trim() : "New Social Shuffle Meetup";
        String datePart = event.getDate() != null && !event.getDate().isBlank() ? event.getDate().trim() : "Upcoming weekend";
        String timePart = event.getTime() != null && !event.getTime().isBlank() ? " · " + event.getTime().trim() : "";
        String venuePart = event.getVenue() != null && !event.getVenue().isBlank() ? " at " + event.getVenue().trim() : "";
        String areaPart = event.getArea() != null && !event.getArea().isBlank() ? " (" + event.getArea().trim() + ")" : "";

        NotificationItem item = new NotificationItem(
                notifId,
                "New Event Published: " + eventTitle,
                datePart + timePart + venuePart + areaPart + ". Grab your seat before tables fill up!",
                "event",
                now,
                false
        );
        item.setCreatedAt(now);
        item.setUserId("role:participant");
        item.setEventId(event.getId());
        item.setChannel("in_app");
        item.setDeliveryStatus("Sent");
        notificationRepository.save(item);
    }

    @GetMapping
    @Cacheable(value = "events", key = "#status != null && !#status.trim().isEmpty() ? #status.trim().toLowerCase() : 'all'")
    public List<ShuffleEvent> getAllEvents(@RequestParam(required = false) String status) {
        if (status != null && !status.trim().isEmpty()) {
            return eventRepository.findByStatusIgnoreCase(status.trim());
        }
        return eventRepository.findAllByOrderByDateDesc();
    }

    @GetMapping("/{id}")
    public ResponseEntity<ShuffleEvent> getEventById(@PathVariable String id) {
        return eventRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @CacheEvict(value = {"events", "communityStats"}, allEntries = true)
    public ShuffleEvent createEvent(@RequestBody ShuffleEvent event) {
        if (event.getId() == null || event.getId().trim().isEmpty()) {
            event.setId("evt-" + (event.getNumber() > 0 ? event.getNumber() : UUID.randomUUID().toString().substring(0, 6)));
        }
        if (event.getStatus() == null || event.getStatus().trim().isEmpty()) {
            event.setStatus("upcoming");
        }
        String now = Instant.now().toString();
        if (event.getCreatedAt() == null) event.setCreatedAt(now);
        event.setUpdatedAt(now);
        ShuffleEvent saved = eventRepository.save(event);
        publishNewEventNotification(saved);
        return saved;
    }

    @PutMapping("/{id}")
    @CacheEvict(value = {"events", "communityStats"}, allEntries = true)
    public ResponseEntity<ShuffleEvent> updateEvent(@PathVariable String id, @RequestBody ShuffleEvent updates) {
        return eventRepository.findById(id).map(existing -> {
            boolean wasPublished = isPublishedStatus(existing.getStatus());
            if (updates.getTitle() != null) existing.setTitle(updates.getTitle());
            if (updates.getDate() != null) existing.setDate(updates.getDate());
            if (updates.getTime() != null) existing.setTime(updates.getTime());
            if (updates.getVenue() != null) existing.setVenue(updates.getVenue());
            if (updates.getAddress() != null) existing.setAddress(updates.getAddress());
            if (updates.getArea() != null) existing.setArea(updates.getArea());
            if (updates.getCategory() != null) existing.setCategory(updates.getCategory());
            if (updates.getCapacity() > 0) existing.setCapacity(updates.getCapacity());
            if (updates.getTicketPrice() >= 0) existing.setTicketPrice(updates.getTicketPrice());
            if (updates.getDescription() != null) existing.setDescription(updates.getDescription());
            if (updates.getNotes() != null) existing.setNotes(updates.getNotes());
            if (updates.getPlannedGames() != null) existing.setPlannedGames(updates.getPlannedGames());
            if (updates.getAssignedVolunteerIds() != null) existing.setAssignedVolunteerIds(updates.getAssignedVolunteerIds());
            if (updates.getStatus() != null) existing.setStatus(updates.getStatus());
            if (updates.getCoverImage() != null) existing.setCoverImage(updates.getCoverImage());
            if (updates.getMapLocation() != null) existing.setMapLocation(updates.getMapLocation());
            existing.setUpdatedAt(Instant.now().toString());
            ShuffleEvent saved = eventRepository.save(existing);
            if (!wasPublished && isPublishedStatus(saved.getStatus())) {
                publishNewEventNotification(saved);
            }
            return ResponseEntity.ok(saved);
        }).orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/volunteers")
    @CacheEvict(value = {"events", "communityStats"}, allEntries = true)
    public ResponseEntity<?> assignEventVolunteers(@PathVariable String id, @RequestBody Map<String, Object> body) {
        Optional<ShuffleEvent> eventOpt = eventRepository.findById(id);
        if (eventOpt.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("success", false, "message", "Event not found"));
        }
        ShuffleEvent event = eventOpt.get();
        List<String> incomingIds = new ArrayList<>();
        if (body != null && body.get("volunteerIds") instanceof List<?> rawList) {
            Set<String> dedup = new LinkedHashSet<>();
            for (Object item : rawList) {
                if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    dedup.add(String.valueOf(item).trim());
                }
            }
            incomingIds.addAll(dedup);
        }

        String nowIso = Instant.now().toString();
        event.setAssignedVolunteerIds(incomingIds);
        event.setUpdatedAt(nowIso);
        ShuffleEvent savedEvent = eventRepository.save(event);

        // Build lookup of all events for recalculating latest volunteered event per volunteer
        Map<String, ShuffleEvent> eventsById = new HashMap<>();
        for (ShuffleEvent ev : eventRepository.findAll()) {
            eventsById.put(ev.getId(), ev);
        }

        Set<String> selectedSet = new HashSet<>(incomingIds);
        List<Volunteer> allVolunteers = volunteerRepository.findAll();
        List<Volunteer> updatedVolunteers = new ArrayList<>();

        for (Volunteer vol : allVolunteers) {
            List<String> currentEvents = new ArrayList<>(vol.getVolunteeredEventIds() != null ? vol.getVolunteeredEventIds() : Collections.emptyList());
            boolean wasAssigned = currentEvents.contains(id);
            boolean isNowAssigned = selectedSet.contains(vol.getId());

            if (isNowAssigned && !wasAssigned) {
                currentEvents.add(id);
            } else if (!isNowAssigned && wasAssigned) {
                currentEvents.removeIf(id::equals);
            } else {
                continue;
            }

            vol.setVolunteeredEventIds(currentEvents);
            // Recompute latest volunteered event from assigned event IDs sorted by date descending
            ShuffleEvent latestEvent = null;
            for (String evId : currentEvents) {
                ShuffleEvent candidate = eventsById.get(evId);
                if (candidate != null) {
                    if (latestEvent == null || safeDate(candidate.getDate()).compareTo(safeDate(latestEvent.getDate())) > 0) {
                        latestEvent = candidate;
                    }
                }
            }
            if (latestEvent != null) {
                vol.setLastVolunteeredEventId(latestEvent.getId());
                vol.setLastVolunteeredEventTitle(latestEvent.getTitle());
                vol.setLastVolunteeredDate(latestEvent.getDate());
            } else if (id.equals(vol.getLastVolunteeredEventId())) {
                vol.setLastVolunteeredEventId(null);
                vol.setLastVolunteeredEventTitle(null);
                vol.setLastVolunteeredDate(null);
            }
            vol.setUpdatedAt(nowIso);
            updatedVolunteers.add(vol);
        }

        if (!updatedVolunteers.isEmpty()) {
            volunteerRepository.saveAll(updatedVolunteers);
        }

        return ResponseEntity.ok(Map.of(
                "success", true,
                "event", savedEvent,
                "volunteers", volunteerRepository.findAllByOrderByNameAsc()
        ));
    }

    private String safeDate(String dateStr) {
        return dateStr != null ? dateStr : "";
    }

    @PostMapping("/{id}/duplicate")
    @CacheEvict(value = {"events", "communityStats"}, allEntries = true)
    public ResponseEntity<ShuffleEvent> duplicateEvent(@PathVariable String id) {
        return eventRepository.findById(id).map(source -> {
            ShuffleEvent clone = new ShuffleEvent();
            int newNum = source.getNumber() + 1;
            clone.setId("evt-" + newNum + "-" + UUID.randomUUID().toString().substring(0, 4));
            clone.setNumber(newNum);
            clone.setTitle(source.getTitle().replaceAll("#\\d+", "#" + newNum) + " (Copy)");
            clone.setDate(source.getDate());
            clone.setTime(source.getTime());
            clone.setVenue(source.getVenue());
            clone.setAddress(source.getAddress());
            clone.setArea(source.getArea());
            clone.setCategory(source.getCategory());
            clone.setCapacity(source.getCapacity());
            clone.setTicketPrice(source.getTicketPrice());
            clone.setDescription(source.getDescription());
            clone.setNotes(source.getNotes());
            clone.setPlannedGames(source.getPlannedGames());
            clone.setCoverImage(source.getCoverImage());
            clone.setMapLocation(source.getMapLocation());
            clone.setStatus("upcoming");
            String now = Instant.now().toString();
            clone.setCreatedAt(now);
            clone.setUpdatedAt(now);
            ShuffleEvent saved = eventRepository.save(clone);
            publishNewEventNotification(saved);
            return ResponseEntity.ok(saved);
        }).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{eventId}/push-notification")
    public ResponseEntity<?> pushNotificationAlias(@PathVariable String eventId,
                                                   @RequestBody NotificationController.EventBroadcastRequest req) {
        return notificationController.sendEventBroadcast(eventId, req);
    }

    @DeleteMapping("/{id}")
    @CacheEvict(value = {"events", "communityStats"}, allEntries = true)
    public ResponseEntity<?> deleteEvent(@PathVariable String id) {
        if (!eventRepository.existsById(id)) {
            return ResponseEntity.status(404).body(Map.of("success", false, "message", "Event not found"));
        }
        eventRepository.deleteById(id);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "id", id,
                "message", "Event deleted from database."
        ));
    }
}
