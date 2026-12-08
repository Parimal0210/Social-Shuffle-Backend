package com.socialshuffle.model;

import com.socialshuffle.converter.StringListConverter;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Entity
@Table(name = "volunteers", indexes = {
    @Index(name = "idx_volunteers_email", columnList = "email"),
    @Index(name = "idx_volunteers_status", columnList = "status")
})
public class Volunteer implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "phone", length = 50)
    private String phone;

    @Column(name = "area", length = 150)
    private String area;

    @Column(name = "category", length = 100)
    private String category = "Game Master";

    @Column(name = "joined_date", length = 50)
    private String joinedDate;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "status", length = 30)
    private String status = "active";

    @Column(name = "participant_id", length = 64)
    private String participantId;

    @Column(name = "application_id", length = 64)
    private String applicationId;

    @Convert(converter = StringListConverter.class)
    @Column(name = "volunteered_event_ids", columnDefinition = "TEXT")
    private List<String> volunteeredEventIds = new ArrayList<>();

    @Column(name = "manual_events_count")
    private int manualEventsCount = 0;

    @Column(name = "free_events_used")
    private int freeEventsUsed = 0;

    @Column(name = "last_volunteered_event_id", length = 64)
    private String lastVolunteeredEventId;

    @Column(name = "last_volunteered_event_title", length = 255)
    private String lastVolunteeredEventTitle;

    @Column(name = "last_volunteered_date", length = 50)
    private String lastVolunteeredDate;

    @Column(name = "created_at", length = 50)
    private String createdAt;

    @Column(name = "updated_at", length = 50)
    private String updatedAt;

    public Volunteer() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getArea() {
        return area;
    }

    public void setArea(String area) {
        this.area = area;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = (category != null && !category.trim().isEmpty()) ? category.trim() : "Game Master";
    }

    public String getJoinedDate() {
        return joinedDate;
    }

    public void setJoinedDate(String joinedDate) {
        this.joinedDate = joinedDate;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = (status != null && !status.trim().isEmpty()) ? status.trim() : "active";
    }

    public String getParticipantId() {
        return participantId;
    }

    public void setParticipantId(String participantId) {
        this.participantId = participantId;
    }

    public String getApplicationId() {
        return applicationId;
    }

    public void setApplicationId(String applicationId) {
        this.applicationId = applicationId;
    }

    public List<String> getVolunteeredEventIds() {
        return volunteeredEventIds;
    }

    public void setVolunteeredEventIds(List<String> volunteeredEventIds) {
        this.volunteeredEventIds = volunteeredEventIds != null ? volunteeredEventIds : new ArrayList<>();
    }

    public int getManualEventsCount() {
        return manualEventsCount;
    }

    public void setManualEventsCount(int manualEventsCount) {
        this.manualEventsCount = manualEventsCount;
    }

    public int getFreeEventsUsed() {
        return freeEventsUsed;
    }

    public void setFreeEventsUsed(int freeEventsUsed) {
        this.freeEventsUsed = Math.max(0, freeEventsUsed);
    }

    public String getLastVolunteeredEventId() {
        return lastVolunteeredEventId;
    }

    public void setLastVolunteeredEventId(String lastVolunteeredEventId) {
        this.lastVolunteeredEventId = lastVolunteeredEventId;
    }

    public String getLastVolunteeredEventTitle() {
        return lastVolunteeredEventTitle;
    }

    public void setLastVolunteeredEventTitle(String lastVolunteeredEventTitle) {
        this.lastVolunteeredEventTitle = lastVolunteeredEventTitle;
    }

    public String getLastVolunteeredDate() {
        return lastVolunteeredDate;
    }

    public void setLastVolunteeredDate(String lastVolunteeredDate) {
        this.lastVolunteeredDate = lastVolunteeredDate;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Volunteer volunteer = (Volunteer) o;
        return Objects.equals(id, volunteer.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
