package com.tutorbridge.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @Mock
    private GuardianProfileRepository guardianProfileRepository;

    @Mock
    private SubjectRepository subjectRepository;

    @Mock
    private AreaRepository areaRepository;

    @InjectMocks
    private ProfileService profileService;

    @Test
    void updateTutorProfileResolvesCatalogNamesAndComputesCompleteness() {
        User user = new User("Tariq Hasan", "tariq@example.com", "hash", "01711000111", Role.TUTOR);
        TutorProfile profile = new TutorProfile(user);
        assertThat(profile.completeness()).isZero();
        assertThat(profile.isReadyToApply()).isFalse();

        Subject math = new Subject("Mathematics");
        Subject physics = new Subject("Physics");
        Area sonadanga = new Area("Sonadanga");

        when(tutorProfileRepository.findByUserId(1L)).thenReturn(Optional.of(profile));
        when(subjectRepository.findByNameIgnoreCase("Mathematics")).thenReturn(Optional.of(math));
        when(subjectRepository.findByNameIgnoreCase("Physics")).thenReturn(Optional.of(physics));
        when(areaRepository.findByNameIgnoreCase("Sonadanga")).thenReturn(Optional.of(sonadanga));
        when(tutorProfileRepository.save(any(TutorProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateTutorProfileRequest request = new UpdateTutorProfileRequest(
                "Tariq Hasan",
                "+880 1711-000111",
                "KUET",
                "Experienced HSC physics tutor",
                List.of("Mathematics", "Physics"),
                List.of("Class 9", "Class 10"),
                List.of("Bangla"),
                List.of("Sonadanga"),
                5000,
                8000);

        TutorProfileResponse response = profileService.updateTutorProfile(1L, request);

        assertThat(response.subjects()).containsExactly("Mathematics", "Physics");
        assertThat(response.preferredAreas()).containsExactly("Sonadanga");
        assertThat(response.phone()).isEqualTo("01711000111");
        assertThat(response.completeness()).isEqualTo(100);
        assertThat(response.readyToApply()).isTrue();
    }

    @Test
    void updateTutorProfileRejectsUnknownSubject() {
        User user = new User("Tariq Hasan", "tariq@example.com", "hash", "01711000111", Role.TUTOR);
        TutorProfile profile = new TutorProfile(user);

        when(tutorProfileRepository.findByUserId(1L)).thenReturn(Optional.of(profile));
        when(subjectRepository.findByNameIgnoreCase("Astrology")).thenReturn(Optional.empty());

        UpdateTutorProfileRequest request = new UpdateTutorProfileRequest(
                null,
                null,
                "KUET",
                null,
                List.of("Astrology"),
                List.of("Class 9"),
                List.of("Bangla"),
                List.of("Sonadanga"),
                5000,
                8000);

        assertThatThrownBy(() -> profileService.updateTutorProfile(1L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Unknown subject: Astrology");
    }

    @Test
    void readyToApplyIgnoresBio() {
        User user = new User("Tutor", "t@example.com", "hash", "01711000111", Role.TUTOR);
        TutorProfile profile = new TutorProfile(user);
        profile.setInstitution("KUET");
        profile.setSubjects(Set.of(new Subject("Mathematics")));
        profile.setClassLevels(Set.of("Class 9"));
        profile.setMediums(Set.of("Bangla"));
        profile.setPreferredAreas(Set.of(new Area("Boyra")));
        profile.setSalaryMin(4000);
        profile.setSalaryMax(6000);
        profile.setBio(null);

        assertThat(profile.isReadyToApply()).isTrue();
        assertThat(profile.completeness()).isEqualTo(88);

        profile.setSalaryMax(null);
        assertThat(profile.isReadyToApply()).isFalse();
    }

    @Test
    void updateGuardianProfileNormalizesPhoneAndResolvesHomeArea() {
        User guardian = new User("Farhana Akter", "farhana@example.com", "hash", null, Role.GUARDIAN);
        GuardianProfile profile = new GuardianProfile(guardian);
        Area nirala = new Area("Nirala");

        when(guardianProfileRepository.findByUserId(2L)).thenReturn(Optional.of(profile));
        when(areaRepository.findByNameIgnoreCase("Nirala")).thenReturn(Optional.of(nirala));
        when(guardianProfileRepository.save(any(GuardianProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        GuardianProfileResponse response = profileService.updateGuardianProfile(
                2L,
                new UpdateGuardianProfileRequest("Farhana Akter", "+880 1711-000111", "Nirala", "Road 4, House 12"));

        assertThat(response.phone()).isEqualTo("01711000111");
        assertThat(response.homeArea()).isEqualTo("Nirala");
        assertThat(response.addressLine()).isEqualTo("Road 4, House 12");
    }

    @Test
    void missingProfilesThrowNotFoundException() {
        when(tutorProfileRepository.findByUserId(99L)).thenReturn(Optional.empty());
        when(guardianProfileRepository.findByUserId(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profileService.getTutorProfile(99L))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> profileService.getGuardianProfile(99L))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> profileService.getPublicTutorCard(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void publicTutorCardExcludesPhoneAndRatingHelpersUpdateAverage() {
        User user = new User("Tariq Hasan", "tariq@example.com", "hash", "01711000111", Role.TUTOR);
        TutorProfile profile = new TutorProfile(user);
        profile.setInstitution("KUET");
        profile.setSubjects(Set.of(new Subject("Physics")));
        profile.setPreferredAreas(Set.of(new Area("Sonadanga")));
        profile.setClassLevels(Set.of("HSC"));
        profile.setMediums(Set.of("Bangla"));
        profile.setSalaryMin(5000);
        profile.setSalaryMax(8000);

        profile.addRating(5);
        profile.addRating(3);
        assertThat(profile.getRatingAvg()).isEqualTo(4.0);
        assertThat(profile.getRatingCount()).isEqualTo(2);

        profile.replaceRating(3, 5);
        assertThat(profile.getRatingAvg()).isEqualTo(5.0);

        profile.removeRating(5);
        assertThat(profile.getRatingCount()).isEqualTo(1);
        assertThat(profile.getRatingAvg()).isEqualTo(5.0);

        when(tutorProfileRepository.findByUserId(5L)).thenReturn(Optional.of(profile));
        PublicTutorCardResponse card = profileService.getPublicTutorCard(5L);
        assertThat(card.institution()).isEqualTo("KUET");
        assertThat(card.ratingAvg()).isEqualTo(5.0);
    }
}
