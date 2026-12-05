package com.tutorbridge.config;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.application.ApplicationStatus;
import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.AreaRepository;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.catalog.SubjectRepository;
import com.tutorbridge.demo.DemoMode;
import com.tutorbridge.demo.DemoSession;
import com.tutorbridge.demo.DemoSessionRepository;
import com.tutorbridge.notification.Notification;
import com.tutorbridge.notification.NotificationRepository;
import com.tutorbridge.review.Review;
import com.tutorbridge.review.ReviewRepository;
import com.tutorbridge.tuition.PostStatus;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.tuition.TuitionPostRepository;
import com.tutorbridge.user.GuardianProfile;
import com.tutorbridge.user.GuardianProfileRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Synthetic, opt-in demo fixture. Never loaded by ordinary dev, test, or production profiles. */
@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {
    private final UserRepository users;
    private final GuardianProfileRepository guardians;
    private final TutorProfileRepository tutors;
    private final TuitionPostRepository posts;
    private final ApplicationRepository applications;
    private final DemoSessionRepository demos;
    private final ReviewRepository reviews;
    private final NotificationRepository notifications;
    private final AreaRepository areas;
    private final SubjectRepository subjects;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public DemoDataSeeder(UserRepository users, GuardianProfileRepository guardians,
            TutorProfileRepository tutors, TuitionPostRepository posts, ApplicationRepository applications,
            DemoSessionRepository demos, ReviewRepository reviews, NotificationRepository notifications,
            AreaRepository areas, SubjectRepository subjects, PasswordEncoder encoder, Clock clock,
            EntityManager entityManager, JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.users = users;
        this.guardians = guardians;
        this.tutors = tutors;
        this.posts = posts;
        this.applications = applications;
        this.demos = demos;
        this.reviews = reviews;
        this.notifications = notifications;
        this.areas = areas;
        this.subjects = subjects;
        this.encoder = encoder;
        this.clock = clock;
        this.entityManager = entityManager;
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    @Override
    public void run(ApplicationArguments args) {
        transactions.executeWithoutResult(status -> seed());
    }

    private void seed() {
        if (users.countByRole(Role.GUARDIAN) > 0) return;

        List<Area> areaList = areas.findAllByOrderByNameAsc();
        List<Subject> subjectList = subjects.findAllByOrderByNameAsc();
        if (areaList.isEmpty() || subjectList.isEmpty()) {
            throw new IllegalStateException("Flyway catalog data is required for the demo profile.");
        }
        String hash = encoder.encode("Demo12345");
        List<User> guardianUsers = new ArrayList<>();
        List<User> tutorUsers = new ArrayList<>();
        List<Object[]> history = new ArrayList<>();
        String[] guardianNames = {"Farhana Rahman", "Nusrat Jahan", "Rezaul Karim", "Shamima Akter", "Mahmud Hasan"};
        String[] tutorNames = {"Sadia Islam", "Arif Hossain", "Maliha Sultana", "Rafi Ahmed", "Tasnim Nahar",
            "Sabbir Khan", "Nabila Chowdhury", "Tanim Roy", "Ayesha Begum", "Imran Hossain",
            "Faria Ahmed", "Nafis Rahman", "Rumana Akter", "Shakib Hasan", "Mim Sultana"};

        for (int i = 0; i < guardianNames.length; i++) {
            User user = users.save(new User(guardianNames[i], "demo.guardian" + (i + 1) + "@tutorbridge.example",
                hash, "0171000" + String.format("%04d", i + 1), Role.GUARDIAN));
            GuardianProfile profile = new GuardianProfile(user);
            profile.setHomeArea(areaList.get(i % areaList.size()));
            profile.setAddressLine("Khulna demo address " + (i + 1));
            guardians.save(profile);
            guardianUsers.add(user);
            history.add(new Object[] {"users", user.getId(), 13 - i});
        }
        for (int i = 0; i < tutorNames.length + 1; i++) {
            boolean spam = i == tutorNames.length;
            User user = new User(spam ? "Suspended Spam Tutor" : tutorNames[i],
                spam ? "demo.spam@tutorbridge.example" : "demo.tutor" + (i + 1) + "@tutorbridge.example",
                hash, "0181000" + String.format("%04d", i + 1), Role.TUTOR);
            if (spam) user.setStatus(UserStatus.SUSPENDED);
            users.save(user);
            TutorProfile profile = new TutorProfile(user);
            profile.setInstitution(spam ? "Demo account" : i % 2 == 0 ? "Khulna University" : "KUET");
            profile.setBio(spam ? "Suspended example account." : "Experienced Khulna tutor for school students.");
            profile.setSubjects(Set.of(subjectList.get(i % subjectList.size()), subjectList.get((i + 1) % subjectList.size())));
            profile.setPreferredAreas(Set.of(areaList.get(i % areaList.size()), areaList.get((i + 1) % areaList.size())));
            profile.setClassLevels(Set.of("Class 8", "Class 9", "Class 10"));
            profile.setMediums(Set.of("Bangla", "English"));
            profile.setSalaryMin(3000);
            profile.setSalaryMax(12000);
            profile.setVerified(!spam && i < 10);
            tutors.save(profile);
            tutorUsers.add(user);
            history.add(new Object[] {"users", user.getId(), Math.max(0, 13 - i)});
        }

        String[] titles = {"Class 8 Mathematics in Sonadanga", "Class 9 English support", "Class 10 Physics coaching",
            "Class 8 Science tutor", "Class 9 Mathematics after school", "Class 10 ICT trial lesson",
            "Class 8 English and Science", "Class 9 Physics tuition", "Class 10 Higher Math tuition", "Class 8 Chemistry help"};
        List<TuitionPost> postList = new ArrayList<>();
        for (int i = 0; i < titles.length; i++) {
            TuitionPost post = posts.save(new TuitionPost(guardianUsers.get(i % guardianUsers.size()),
                areaList.get(i % areaList.size()), new LinkedHashSet<>(Set.of(subjectList.get(i % subjectList.size()))),
                titles[i], i % 2 == 0 ? "Class 8" : "Class 9", i % 2 == 0 ? "Bangla" : "English",
                4500 + i * 300, 4, "Synthetic TutorBridge demonstration tuition in Khulna."));
            postList.add(post);
            history.add(new Object[] {"tuition_posts", post.getId(), 13 - i});
        }

        add(postList.get(4), tutorUsers.get(0), ApplicationStatus.APPLIED, history, 11);
        add(postList.get(4), tutorUsers.get(1), ApplicationStatus.SHORTLISTED, history, 10);
        add(postList.get(4), tutorUsers.get(2), ApplicationStatus.REJECTED, history, 9);
        Application activeDemo = add(postList.get(5), tutorUsers.get(3), ApplicationStatus.DEMO_SCHEDULED, history, 8);
        add(postList.get(5), tutorUsers.get(4), ApplicationStatus.APPLIED, history, 7);
        add(postList.get(5), tutorUsers.get(5), ApplicationStatus.WITHDRAWN, history, 6);
        add(postList.get(6), tutorUsers.get(6), ApplicationStatus.SHORTLISTED, history, 6);
        add(postList.get(6), tutorUsers.get(7), ApplicationStatus.REJECTED, history, 5);
        add(postList.get(7), tutorUsers.get(8), ApplicationStatus.ACCEPTED, history, 5);
        add(postList.get(7), tutorUsers.get(9), ApplicationStatus.REJECTED, history, 4);
        add(postList.get(7), tutorUsers.get(10), ApplicationStatus.REJECTED, history, 3);
        add(postList.get(8), tutorUsers.get(11), ApplicationStatus.ACCEPTED, history, 3);
        add(postList.get(8), tutorUsers.get(12), ApplicationStatus.REJECTED, history, 2);
        add(postList.get(9), tutorUsers.get(13), ApplicationStatus.WITHDRAWN, history, 1);

        for (int i = 0; i < postList.size(); i++) {
            if (i >= 4 && i <= 6) postList.get(i).setStatus(PostStatus.IN_REVIEW);
            else if (i == 7 || i == 8) postList.get(i).setStatus(PostStatus.FILLED);
            else if (i == 9) postList.get(i).setStatus(PostStatus.CLOSED);
        }
        DemoSession demo = demos.save(new DemoSession(activeDemo, clock.instant().plus(3, ChronoUnit.DAYS),
            DemoMode.IN_PERSON, "Sonadanga, Khulna", "Bring class notes for the trial."));
        history.add(new Object[] {"demo_sessions", demo.getId(), 2});

        Review review = reviews.save(new Review(postList.get(7), postList.get(7).getGuardian(), tutorUsers.get(8),
            5, "Patient and clear explanation of Physics concepts."));
        tutors.findByUserId(tutorUsers.get(8).getId()).orElseThrow().addRating(review.getRating());
        history.add(new Object[] {"reviews", review.getId(), 1});
        Notification guardianNotice = notifications.save(new Notification(postList.get(5).getGuardian(),
            "DEMO_SCHEDULED", "Your demo session is ready to view.", "#demos"));
        Notification tutorNotice = notifications.save(new Notification(tutorUsers.get(3),
            "DEMO_SCHEDULED", "A guardian scheduled a trial session.", "#demos"));
        tutorNotice.setRead(true);
        history.add(new Object[] {"notifications", guardianNotice.getId(), 1});
        history.add(new Object[] {"notifications", tutorNotice.getId(), 0});

        // Auditing writes current timestamps on insert. Flush before backdating, then use a
        // parameterized SQL update so historical dates survive JPA's auditing callbacks.
        entityManager.flush();
        for (Object[] entry : history) {
            String table = (String) entry[0]; // Table names are fixed literals above, never user input.
            Instant time = clock.instant().minus((int) entry[2], ChronoUnit.DAYS);
            jdbc.update("update " + table + " set created_at = ?, updated_at = ? where id = ?",
                Timestamp.from(time), Timestamp.from(time), entry[1]);
        }
        entityManager.clear();
    }

    private Application add(TuitionPost post, User tutor, ApplicationStatus target, List<Object[]> history, int daysAgo) {
        Application application = new Application(post, tutor, "Synthetic demo application.", 70 + daysAgo);
        if (target != ApplicationStatus.APPLIED) {
            if (target == ApplicationStatus.WITHDRAWN) application.state().withdraw(application);
            else if (target == ApplicationStatus.REJECTED) application.state().reject(application);
            else {
                application.state().shortlist(application);
                if (target == ApplicationStatus.DEMO_SCHEDULED || target == ApplicationStatus.ACCEPTED) {
                    application.state().scheduleDemo(application);
                    if (target == ApplicationStatus.ACCEPTED) application.state().accept(application);
                }
            }
        }
        applications.save(application);
        history.add(new Object[] {"applications", application.getId(), daysAgo});
        return application;
    }
}
