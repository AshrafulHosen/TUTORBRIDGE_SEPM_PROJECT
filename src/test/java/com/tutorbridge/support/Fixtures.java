package com.tutorbridge.support;

import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.User;
import java.lang.reflect.Field;
import java.util.Set;

/**
 * In-memory domain object builders for unit tests.
 */
public final class Fixtures {

    private Fixtures() {
    }

    public static User guardian(Long id, String name, String email) {
        User user = new User(name, email, "$2a$12$hash", "01711000001", Role.GUARDIAN);
        return withId(user, id);
    }

    public static User tutorUser(Long id, String name, String email) {
        User user = new User(name, email, "$2a$12$hash", "01811000001", Role.TUTOR);
        return withId(user, id);
    }

    public static TutorProfile tutorProfile(
            User user,
            Set<Subject> subjects,
            Set<Area> areas,
            Set<String> classLevels,
            Set<String> mediums,
            Integer salaryMin,
            Integer salaryMax) {
        TutorProfile profile = new TutorProfile(user);
        profile.setInstitution("KUET");
        profile.setSubjects(subjects);
        profile.setPreferredAreas(areas);
        profile.setClassLevels(classLevels);
        profile.setMediums(mediums);
        profile.setSalaryMin(salaryMin);
        profile.setSalaryMax(salaryMax);
        return withId(profile, user.getId());
    }

    public static TuitionPost post(
            Long id,
            User guardian,
            Area area,
            Set<Subject> subjects,
            String title,
            String classLevel,
            String medium,
            int salary) {
        TuitionPost post = new TuitionPost(
                guardian, area, subjects, title, classLevel, medium, salary, 4, "Need experienced tutor");
        return withId(post, id);
    }

    public static <T> T withId(T entity, Long id) {
        if (id == null) {
            return entity;
        }
        Class<?> type = entity.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField("id");
                field.setAccessible(true);
                field.set(entity, id);
                return entity;
            } catch (NoSuchFieldException ex) {
                type = type.getSuperclass();
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
        throw new IllegalStateException("No id field found on " + entity.getClass().getName());
    }
}
