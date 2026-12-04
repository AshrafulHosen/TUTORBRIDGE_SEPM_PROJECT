package com.tutorbridge.user;

import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.AreaRepository;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.catalog.SubjectRepository;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.user.dto.ProfileDtos.GuardianProfileResponse;
import com.tutorbridge.user.dto.ProfileDtos.PublicTutorCardResponse;
import com.tutorbridge.user.dto.ProfileDtos.TutorProfileResponse;
import com.tutorbridge.user.dto.ProfileDtos.UpdateGuardianProfileRequest;
import com.tutorbridge.user.dto.ProfileDtos.UpdateTutorProfileRequest;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages tutor and guardian profiles, resolving catalog names and normalizing contact details.
 */
@Service
public class ProfileService {

    private final TutorProfileRepository tutorProfileRepository;
    private final GuardianProfileRepository guardianProfileRepository;
    private final SubjectRepository subjectRepository;
    private final AreaRepository areaRepository;

    public ProfileService(
            TutorProfileRepository tutorProfileRepository,
            GuardianProfileRepository guardianProfileRepository,
            SubjectRepository subjectRepository,
            AreaRepository areaRepository) {
        this.tutorProfileRepository = tutorProfileRepository;
        this.guardianProfileRepository = guardianProfileRepository;
        this.subjectRepository = subjectRepository;
        this.areaRepository = areaRepository;
    }

    @Transactional(readOnly = true)
    public TutorProfileResponse getTutorProfile(Long userId) {
        TutorProfile profile = tutorProfileRepository
                .findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Tutor profile not found."));
        return toTutorResponse(profile);
    }

    @Transactional
    public TutorProfileResponse updateTutorProfile(Long userId, UpdateTutorProfileRequest request) {
        TutorProfile profile = tutorProfileRepository
                .findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Tutor profile not found."));

        if (request.salaryMax() < request.salaryMin()) {
            throw new BadRequestException("Maximum salary must be at least the minimum salary.");
        }

        Set<Subject> resolvedSubjects = resolveSubjects(request.subjects());
        Set<Area> resolvedAreas = resolveAreas(request.preferredAreas());

        User user = profile.getUser();
        if (request.name() != null && !request.name().isBlank()) {
            user.setName(request.name().trim());
        }
        if (request.phone() != null && !request.phone().isBlank()) {
            user.setPhone(normalizePhone(request.phone()));
        }

        profile.setInstitution(request.institution().trim());
        profile.setBio(request.bio() == null ? null : request.bio().trim());
        profile.setSubjects(resolvedSubjects);
        profile.setPreferredAreas(resolvedAreas);
        profile.setClassLevels(trimSet(request.classLevels()));
        profile.setMediums(trimSet(request.mediums()));
        profile.setSalaryMin(request.salaryMin());
        profile.setSalaryMax(request.salaryMax());

        return toTutorResponse(tutorProfileRepository.save(profile));
    }

    @Transactional(readOnly = true)
    public GuardianProfileResponse getGuardianProfile(Long userId) {
        GuardianProfile profile = guardianProfileRepository
                .findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Guardian profile not found."));
        return toGuardianResponse(profile);
    }

    @Transactional
    public GuardianProfileResponse updateGuardianProfile(Long userId, UpdateGuardianProfileRequest request) {
        GuardianProfile profile = guardianProfileRepository
                .findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Guardian profile not found."));

        User user = profile.getUser();
        if (request.name() != null && !request.name().isBlank()) {
            user.setName(request.name().trim());
        }
        if (request.phone() != null && !request.phone().isBlank()) {
            user.setPhone(normalizePhone(request.phone()));
        }

        if (request.homeArea() != null && !request.homeArea().isBlank()) {
            Area area = areaRepository
                    .findByNameIgnoreCase(request.homeArea().trim())
                    .orElseThrow(() -> new BadRequestException("Unknown area: " + request.homeArea().trim()));
            profile.setHomeArea(area);
        } else {
            profile.setHomeArea(null);
        }

        profile.setAddressLine(request.addressLine() == null ? null : request.addressLine().trim());

        return toGuardianResponse(guardianProfileRepository.save(profile));
    }

    @Transactional(readOnly = true)
    public PublicTutorCardResponse getPublicTutorCard(Long tutorUserId) {
        TutorProfile profile = tutorProfileRepository
                .findByUserId(tutorUserId)
                .filter(p -> p.getUser().isActive())
                .orElseThrow(() -> new NotFoundException("Tutor not found."));

        return new PublicTutorCardResponse(
                profile.getUser().getId(),
                profile.getUser().getName(),
                profile.getInstitution(),
                profile.getBio(),
                profile.getSubjects().stream().map(Subject::getName).sorted().toList(),
                profile.getClassLevels().stream().sorted().toList(),
                profile.getMediums().stream().sorted().toList(),
                profile.getPreferredAreas().stream().map(Area::getName).sorted().toList(),
                profile.getSalaryMin(),
                profile.getSalaryMax(),
                profile.isVerified(),
                profile.getRatingAvg(),
                profile.getRatingCount());
    }

    public static String normalizePhone(String raw) {
        String compact = raw.trim().replaceAll("[\\s\\-()]", "");
        if (compact.startsWith("+880")) {
            compact = "0" + compact.substring(4);
        } else if (compact.startsWith("880") && compact.length() == 13) {
            compact = "0" + compact.substring(3);
        }
        if (!compact.matches("^01[3-9]\\d{8}$")) {
            throw new BadRequestException("Enter a valid Bangladeshi phone number, like 01711000111.");
        }
        return compact;
    }

    private Set<Subject> resolveSubjects(List<String> names) {
        Set<Subject> resolved = new LinkedHashSet<>();
        for (String name : names) {
            String trimmed = name.trim();
            Subject subject = subjectRepository
                    .findByNameIgnoreCase(trimmed)
                    .orElseThrow(() -> new BadRequestException("Unknown subject: " + trimmed));
            resolved.add(subject);
        }
        return resolved;
    }

    private Set<Area> resolveAreas(List<String> names) {
        Set<Area> resolved = new LinkedHashSet<>();
        for (String name : names) {
            String trimmed = name.trim();
            Area area = areaRepository
                    .findByNameIgnoreCase(trimmed)
                    .orElseThrow(() -> new BadRequestException("Unknown area: " + trimmed));
            resolved.add(area);
        }
        return resolved;
    }

    private static Set<String> trimSet(List<String> values) {
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            result.add(value.trim());
        }
        return result;
    }

    private static TutorProfileResponse toTutorResponse(TutorProfile profile) {
        User user = profile.getUser();
        return new TutorProfileResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getPhone(),
                profile.getInstitution(),
                profile.getBio(),
                profile.getSubjects().stream().map(Subject::getName).sorted().toList(),
                profile.getClassLevels().stream().sorted().toList(),
                profile.getMediums().stream().sorted().toList(),
                profile.getPreferredAreas().stream().map(Area::getName).sorted().toList(),
                profile.getSalaryMin(),
                profile.getSalaryMax(),
                profile.isVerified(),
                profile.getRatingAvg(),
                profile.getRatingCount(),
                profile.completeness(),
                profile.isReadyToApply());
    }

    private static GuardianProfileResponse toGuardianResponse(GuardianProfile profile) {
        User user = profile.getUser();
        return new GuardianProfileResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getPhone(),
                profile.getHomeArea() == null ? null : profile.getHomeArea().getName(),
                profile.getAddressLine());
    }
}
