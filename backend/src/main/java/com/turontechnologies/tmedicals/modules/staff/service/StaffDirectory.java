package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.Module;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only facts about staff that other modules show next to their own records. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StaffDirectory {

    private final StaffRepository staff;

    /**
     * Who can be booked as a doctor: active staff in the Consultation department whose role can
     * conduct consultations (consultation 3). Sorted by name.
     */
    public List<StaffRef> doctors(String hospitalId) {
        return staff.findByHospitalIdAndStatus(hospitalId, StaffStatus.ACTIVE).stream()
                .filter(StaffDirectory::isDoctor)
                .sorted(Comparator.comparing(Staff::getName, String.CASE_INSENSITIVE_ORDER))
                .map(StaffDirectory::ref)
                .toList();
    }

    public Optional<StaffRef> activeDoctor(String hospitalId, String id) {
        return staff.findById(id)
                .filter(s -> s.getHospitalId().equals(hospitalId) && s.getStatus() == StaffStatus.ACTIVE)
                .filter(StaffDirectory::isDoctor)
                .map(StaffDirectory::ref);
    }

    /** One query for a page of rows. Ids with no staff member are left out. */
    public Map<String, StaffRef> refs(Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        return staff.findAllById(Set.copyOf(ids)).stream()
                .map(StaffDirectory::ref)
                .collect(Collectors.toMap(StaffRef::id, Function.identity()));
    }

    /** Who a notification can reach: an active staff member and their email. */
    public record Contact(String id, String email) {}

    /** The active staff of this hospital among {@code ids}. */
    public List<Contact> contacts(String hospitalId, Collection<String> ids) {
        if (ids.isEmpty()) return List.of();
        return staff.findAllById(Set.copyOf(ids)).stream()
                .filter(s -> hospitalId.equals(s.getHospitalId()) && s.getStatus() == StaffStatus.ACTIVE)
                .map(StaffDirectory::contact)
                .toList();
    }

    /** Active staff whose role has at least {@code level} in {@code module}. */
    public List<Contact> team(String hospitalId, Module module, int level) {
        return staff.findByHospitalIdAndStatus(hospitalId, StaffStatus.ACTIVE).stream()
                .filter(s -> s.getRole().getPerms().getOrDefault(module, 0) >= level)
                .map(StaffDirectory::contact)
                .toList();
    }

    /** Someone who can appear on the roster. */
    public record Member(String id, String name, String title, Set<Department> departments, String photo,
            boolean active) {}

    /** Active staff of this hospital, sorted by name. */
    public List<Member> activeMembers(String hospitalId) {
        return staff.findByHospitalIdAndStatus(hospitalId, StaffStatus.ACTIVE).stream()
                .sorted(Comparator.comparing(Staff::getName, String.CASE_INSENSITIVE_ORDER))
                .map(StaffDirectory::member)
                .toList();
    }

    /** These staff of this hospital, active or not, by ID. */
    public Map<String, Member> members(String hospitalId, Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        return staff.findAllById(Set.copyOf(ids)).stream()
                .filter(s -> hospitalId.equals(s.getHospitalId()))
                .map(StaffDirectory::member)
                .collect(Collectors.toMap(Member::id, Function.identity()));
    }

    private static Member member(Staff s) {
        return new Member(s.getId(), s.getName(), s.getTitle(), Set.copyOf(s.getDepartments()), s.getPhoto(),
                s.getStatus() == StaffStatus.ACTIVE);
    }

    private static Contact contact(Staff s) {
        return new Contact(s.getId(), s.getEmail());
    }

    private static boolean isDoctor(Staff s) {
        return s.getDepartments().contains(Department.CONSULTATION)
                && s.getRole().getPerms().getOrDefault(Module.CONSULTATION, 0) >= 3;
    }

    private static StaffRef ref(Staff s) {
        return new StaffRef(s.getId(), s.getName(), s.getTitle());
    }
}
