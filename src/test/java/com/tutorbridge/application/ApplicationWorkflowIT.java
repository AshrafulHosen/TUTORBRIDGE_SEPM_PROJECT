package com.tutorbridge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.application.dto.ApplicationDtos.ApplyRequest;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.AreaRepository;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.catalog.SubjectRepository;
import com.tutorbridge.demo.DemoMode;
import com.tutorbridge.demo.dto.DemoDtos.DemoRequest;
import com.tutorbridge.support.IntegrationTest;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

class ApplicationWorkflowIT extends IntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TutorProfileRepository tutorProfileRepository;

    @Autowired
    private TuitionPostRepository tuitionPostRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private AreaRepository areaRepository;

    @Test
    void tutorSuccessfullyAppliesAndReceives201() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000111");
        Account tutor = account(Role.TUTOR, true, "01711000111");
        TuitionPost post = post(guardian.user());

        call(HttpMethod.POST, "/api/posts/" + post.getId() + "/applications", tutor.token(),
                new ApplyRequest("I teach mathematics."))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.storedMatchScore").value(100));

        assertThat(applicationRepository.existsByPostIdAndTutorId(post.getId(), tutor.user().getId())).isTrue();
        assertThat(tuitionPostRepository.findById(post.getId()).orElseThrow().getStatus())
                .isEqualTo(PostStatus.IN_REVIEW);
    }

    @Test
    void guardianSuccessfullyListsApplicants() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000112");
        Account tutor = account(Role.TUTOR, true, "01711000112");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.GET, "/api/posts/" + application.getPost().getId() + "/applications",
                guardian.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(application.getId()))
                .andExpect(jsonPath("$[0].storedMatchScore").value(100))
                .andExpect(jsonPath("$[0].liveMatchScore").value(100));
    }

    @Test
    void guardianSuccessfullyShortlistsApplication() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000113");
        Account tutor = account(Role.TUTOR, true, "01711000113");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.POST, "/api/applications/" + application.getId() + "/shortlist",
                guardian.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHORTLISTED"));

        assertThat(applicationRepository.findById(application.getId()).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.SHORTLISTED);
    }

    @Test
    void demoScheduledApplicationCanBeAccepted() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000114");
        Account tutor = account(Role.TUTOR, true, "01711000114");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.DEMO_SCHEDULED);

        call(HttpMethod.POST, "/api/applications/" + application.getId() + "/accept",
                guardian.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        assertThat(applicationRepository.findById(application.getId()).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.ACCEPTED);
    }

    @Test
    void acceptanceMarksPostFilled() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000115");
        Account tutor = account(Role.TUTOR, true, "01711000115");
        TuitionPost post = post(guardian.user());
        Application selected = application(post, tutor.user(), ApplicationStatus.DEMO_SCHEDULED);

        call(HttpMethod.POST, "/api/applications/" + selected.getId() + "/accept",
                guardian.token(), null)
                .andExpect(status().isOk());

        assertThat(tuitionPostRepository.findById(post.getId()).orElseThrow().getStatus())
                .isEqualTo(PostStatus.FILLED);
    }

    @Test
    void acceptanceRejectsOtherActiveApplications() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000116");
        Account selectedTutor = account(Role.TUTOR, true, "01711000116");
        Account otherTutor = account(Role.TUTOR, true, "01711000117");
        TuitionPost post = post(guardian.user());
        Application selected = application(post, selectedTutor.user(), ApplicationStatus.DEMO_SCHEDULED);
        Application other = application(post, otherTutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.POST, "/api/applications/" + selected.getId() + "/accept",
                guardian.token(), null)
                .andExpect(status().isOk());

        assertThat(applicationRepository.findById(other.getId()).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.REJECTED);
    }

    @Test
    void directAcceptanceFromShortlistedReturns409() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000117");
        Account tutor = account(Role.TUTOR, true, "01711000118");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.SHORTLISTED);

        call(HttpMethod.POST, "/api/applications/" + application.getId() + "/accept",
                guardian.token(), null)
                .andExpect(status().isConflict());

        assertThat(applicationRepository.findById(application.getId()).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.SHORTLISTED);
    }

    @Test
    void anotherGuardianReceives404ForApplicantList() throws Exception {
        Account owner = account(Role.GUARDIAN, false, "01911000118");
        Account other = account(Role.GUARDIAN, false, "01911000119");
        Account tutor = account(Role.TUTOR, true, "01711000119");
        Application application = application(post(owner.user()), tutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.GET, "/api/posts/" + application.getPost().getId() + "/applications",
                other.token(), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void phoneIsMaskedBeforeShortlisting() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000120");
        Account tutor = account(Role.TUTOR, true, "01711000111");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.GET, "/api/posts/" + application.getPost().getId() + "/applications",
                guardian.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tutor.phone").value("017\u2022\u2022\u2022\u2022\u2022111"));
    }

    @Test
    void phoneIsVisibleAfterShortlisting() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000121");
        Account tutor = account(Role.TUTOR, true, "01711000111");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.SHORTLISTED);

        call(HttpMethod.GET, "/api/posts/" + application.getPost().getId() + "/applications",
                guardian.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tutor.phone").value("01711000111"));
    }

    @Test
    void incompleteTutorProfileReturns409() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000122");
        Account tutor = account(Role.TUTOR, false, "01711000122");
        TuitionPost post = post(guardian.user());

        call(HttpMethod.POST, "/api/posts/" + post.getId() + "/applications", tutor.token(),
                new ApplyRequest("Please consider me."))
                .andExpect(status().isConflict());
    }

    @Test
    void duplicateApplicationReturns409() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000123");
        Account tutor = account(Role.TUTOR, true, "01711000123");
        TuitionPost post = post(guardian.user());

        call(HttpMethod.POST, "/api/posts/" + post.getId() + "/applications", tutor.token(),
                new ApplyRequest("First"))
                .andExpect(status().isCreated());
        call(HttpMethod.POST, "/api/posts/" + post.getId() + "/applications", tutor.token(),
                new ApplyRequest("Second"))
                .andExpect(status().isConflict());
    }

    @Test
    void guardianAttemptingToApplyReceives403() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000124");
        TuitionPost post = post(guardian.user());

        call(HttpMethod.POST, "/api/posts/" + post.getId() + "/applications", guardian.token(),
                new ApplyRequest("Not allowed"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownPostReturns404() throws Exception {
        Account tutor = account(Role.TUTOR, true, "01711000125");

        call(HttpMethod.POST, "/api/posts/999999999/applications", tutor.token(),
                new ApplyRequest("Unknown"))
                .andExpect(status().isNotFound());
    }

    @Test
    void tutorCanWithdrawWhileApplied() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000126");
        Account tutor = account(Role.TUTOR, true, "01711000126");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.POST, "/api/applications/" + application.getId() + "/withdraw",
                tutor.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));
    }

    @Test
    void withdrawalFromShortlistedReturns409() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000127");
        Account tutor = account(Role.TUTOR, true, "01711000127");
        Application application = application(post(guardian.user()), tutor.user(), ApplicationStatus.SHORTLISTED);

        call(HttpMethod.POST, "/api/applications/" + application.getId() + "/withdraw",
                tutor.token(), null)
                .andExpect(status().isConflict());

        assertThat(applicationRepository.findById(application.getId()).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.SHORTLISTED);
    }

    @Test
    void anotherTutorCannotWithdrawSomeoneElsesApplication() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000128");
        Account owner = account(Role.TUTOR, true, "01711000128");
        Account other = account(Role.TUTOR, true, "01711000129");
        Application application = application(post(guardian.user()), owner.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.POST, "/api/applications/" + application.getId() + "/withdraw",
                other.token(), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        call(HttpMethod.GET, "/api/applications/mine", null, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tutorMineExcludesOtherTutorsApplications() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000130");
        Account firstTutor = account(Role.TUTOR, true, "01711000130");
        Account secondTutor = account(Role.TUTOR, true, "01711000131");
        TuitionPost post = post(guardian.user());
        Application own = application(post, firstTutor.user(), ApplicationStatus.APPLIED);
        application(post, secondTutor.user(), ApplicationStatus.APPLIED);

        call(HttpMethod.GET, "/api/applications/mine", firstTutor.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(own.getId()));
    }

    @Test
    void committedWorkflowDeliversScopedNotificationsAndReadAllDoesNotLeak() throws Exception {
        Account guardian = account(Role.GUARDIAN, false, "01911000132");
        Account selectedTutor = account(Role.TUTOR, true, "01711000132");
        Account otherTutor = account(Role.TUTOR, true, "01711000133");
        TuitionPost post = post(guardian.user());
        String applyPath = "/api/posts/" + post.getId() + "/applications";
        long selectedId = json(call(HttpMethod.POST, applyPath, selectedTutor.token(),
                new ApplyRequest("Ready to teach"))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
        call(HttpMethod.POST, applyPath, otherTutor.token(), new ApplyRequest("Also ready"))
                .andExpect(status().isCreated());
        call(HttpMethod.GET, "/api/notifications", guardian.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2))
                .andExpect(jsonPath("$.items[0].type").value("APPLICATION_SUBMITTED"))
                .andExpect(jsonPath("$.items[0].link").value("#post/" + post.getId()));
        call(HttpMethod.GET, "/api/notifications", selectedTutor.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        call(HttpMethod.POST, applyPath, selectedTutor.token(), new ApplyRequest("Duplicate"))
                .andExpect(status().isConflict());
        call(HttpMethod.GET, "/api/notifications", guardian.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(2));

        call(HttpMethod.POST, "/api/applications/" + selectedId + "/shortlist", guardian.token(), null)
                .andExpect(status().isOk());
        call(HttpMethod.GET, "/api/notifications", selectedTutor.token(), null)
                .andExpect(jsonPath("$.items[0].type").value("APPLICATION_SHORTLISTED"))
                .andExpect(jsonPath("$.items[0].link").value("#applications"));
        call(HttpMethod.POST, "/api/applications/" + selectedId + "/demo", guardian.token(),
                new DemoRequest(Instant.now().plusSeconds(172800), DemoMode.ONLINE, "Meeting", null))
                .andExpect(status().isCreated());
        call(HttpMethod.GET, "/api/notifications", selectedTutor.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(2))
                .andExpect(jsonPath("$.items[0].type").value("DEMO_SCHEDULED"));

        call(HttpMethod.POST, "/api/applications/" + selectedId + "/accept", guardian.token(), null)
                .andExpect(status().isOk());
        call(HttpMethod.GET, "/api/notifications", selectedTutor.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(3))
                .andExpect(jsonPath("$.items[0].type").value("APPLICATION_ACCEPTED"));
        var rejected = json(call(HttpMethod.GET, "/api/notifications", otherTutor.token(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2)).andReturn());
        assertThat(rejected.get("items").toString()).contains("APPLICATION_REJECTED", "POST_FILLED");

        call(HttpMethod.POST, "/api/notifications/read-all", selectedTutor.token(), null)
                .andExpect(status().isNoContent());
        call(HttpMethod.GET, "/api/notifications", selectedTutor.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(0))
                .andExpect(jsonPath("$.items[0].read").value(true));
        call(HttpMethod.GET, "/api/notifications", otherTutor.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(2));
        call(HttpMethod.GET, "/api/notifications", guardian.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(2));
        call(HttpMethod.POST, "/api/notifications/read-all", guardian.token(), null)
                .andExpect(status().isNoContent());
        call(HttpMethod.GET, "/api/notifications", guardian.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(0));
        call(HttpMethod.GET, "/api/notifications", otherTutor.token(), null)
                .andExpect(jsonPath("$.unreadCount").value(2));
    }

    private Account account(Role role, boolean completeTutorProfile, String phone) throws Exception {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@workflow.test";
        String name = role == Role.TUTOR ? "Workflow Tutor" : "Workflow Guardian";
        String token = register(name, email, "Secret123", phone, role);
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        if (role == Role.TUTOR && completeTutorProfile) {
            TutorProfile profile = tutorProfileRepository.findByUserId(user.getId()).orElseThrow();
            profile.setInstitution("KUET");
            profile.setSubjects(Set.of(subject()));
            profile.setPreferredAreas(Set.of(area()));
            profile.setClassLevels(Set.of("Class 9"));
            profile.setMediums(Set.of("Bangla"));
            profile.setSalaryMin(4000);
            profile.setSalaryMax(7000);
            tutorProfileRepository.save(profile);
        }
        return new Account(token, user);
    }

    private TuitionPost post(User guardian) {
        return tuitionPostRepository.save(new TuitionPost(
                guardian,
                area(),
                Set.of(subject()),
                "Class 9 Mathematics Tutor",
                "Class 9",
                "Bangla",
                5000,
                4,
                "Need a patient tutor"));
    }

    private Application application(TuitionPost post, User tutor, ApplicationStatus status) {
        post.setStatus(PostStatus.IN_REVIEW);
        tuitionPostRepository.save(post);
        Application application = new Application(post, tutor, "Ready to teach", 100);
        switch (status) {
            case APPLIED -> {
            }
            case SHORTLISTED -> application.state().shortlist(application);
            case DEMO_SCHEDULED -> {
                application.state().shortlist(application);
                application.state().scheduleDemo(application);
            }
            case ACCEPTED -> {
                application.state().shortlist(application);
                application.state().scheduleDemo(application);
                application.state().accept(application);
            }
            case REJECTED -> application.state().reject(application);
            case WITHDRAWN -> application.state().withdraw(application);
        }
        return applicationRepository.saveAndFlush(application);
    }

    private Subject subject() {
        return subjectRepository.findByNameIgnoreCase("Mathematics").orElseThrow();
    }

    private Area area() {
        return areaRepository.findByNameIgnoreCase("Sonadanga").orElseThrow();
    }

    private record Account(String token, User user) {
    }
}
