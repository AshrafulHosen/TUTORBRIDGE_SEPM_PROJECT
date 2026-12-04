package com.tutorbridge.catalog;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes static and seeded lookup lists for subjects, areas, class levels, and mediums.
 */
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private static final List<String> CLASS_LEVELS = List.of(
            "Class 1",
            "Class 2",
            "Class 3",
            "Class 4",
            "Class 5",
            "Class 6",
            "Class 7",
            "Class 8",
            "Class 9",
            "Class 10",
            "SSC",
            "HSC",
            "O-Level",
            "A-Level");

    private static final List<String> MEDIUMS = List.of("Bangla", "English", "English Version");

    private final SubjectRepository subjectRepository;
    private final AreaRepository areaRepository;

    public CatalogController(SubjectRepository subjectRepository, AreaRepository areaRepository) {
        this.subjectRepository = subjectRepository;
        this.areaRepository = areaRepository;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public CatalogResponse getCatalog() {
        List<String> subjects = subjectRepository.findAllByOrderByNameAsc().stream()
                .map(Subject::getName)
                .toList();
        List<String> areas = areaRepository.findAllByOrderByNameAsc().stream()
                .map(Area::getName)
                .toList();
        return new CatalogResponse(subjects, areas, CLASS_LEVELS, MEDIUMS);
    }

    public record CatalogResponse(
            List<String> subjects,
            List<String> areas,
            List<String> classLevels,
            List<String> mediums) {
    }
}
