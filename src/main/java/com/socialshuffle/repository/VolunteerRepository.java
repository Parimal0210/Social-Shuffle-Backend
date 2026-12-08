package com.socialshuffle.repository;

import com.socialshuffle.model.Volunteer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface VolunteerRepository extends JpaRepository<Volunteer, String> {

    Optional<Volunteer> findByEmailIgnoreCase(String email);

    Optional<Volunteer> findByApplicationId(String applicationId);

    List<Volunteer> findAllByOrderByNameAsc();
}
