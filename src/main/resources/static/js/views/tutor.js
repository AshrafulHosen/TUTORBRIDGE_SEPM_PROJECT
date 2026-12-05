(function (global) {
    "use strict";

    const esc = (v) => global.App.escapeHtml(v);

    function pipelineHtml(status) {
        if (status === "REJECTED" || status === "WITHDRAWN") {
            return '<span class="pill pill-danger">' + esc(status) + "</span>";
        }
        const steps = ["APPLIED", "SHORTLISTED", "DEMO_SCHEDULED", "ACCEPTED"];
        const currentIdx = steps.indexOf(status);
        return (
            '<div class="stepper">' +
            steps
                .map((step, i) => '<span class="step' + (i <= currentIdx ? " done" : "") + '">' + esc(step.replace("_", " ")) + "</span>")
                .join("") +
            "</div>"
        );
    }

    global.Views = global.Views || {};
    global.Views.TUTOR = {
        recommended: {
            title: "Recommended Tuition",
            async load() {
                const [posts, profile, catalog] = await Promise.all([
                    global.Api.posts.recommended(),
                    global.Api.profile.getTutor(),
                    global.Api.catalog.get()
                ]);
                return { posts: posts || [], profile, catalog };
            },
            render(data) {
                const banner = data.profile && !data.profile.readyToApply
                    ? '<div class="alert alert-warning">Your tutor profile is incomplete (' +
                      esc(data.profile.completeness) +
                      '%). <a href="#profile">Complete your profile</a> before applying.</div>'
                    : "";

                const subjectOpts = '<option value="">All subjects</option>' +
                    ((data.catalog && data.catalog.subjects) || [])
                        .map((s) => '<option value="' + esc(s) + '">' + esc(s) + "</option>")
                        .join("");
                const areaOpts = '<option value="">All areas</option>' +
                    ((data.catalog && data.catalog.areas) || [])
                        .map((a) => '<option value="' + esc(a) + '">' + esc(a) + "</option>")
                        .join("");

                return (
                    banner +
                    '<div class="toolbar"><div class="filter-row">' +
                    '<select id="rec-filter-subject" aria-label="Filter by subject">' + subjectOpts + "</select>" +
                    '<select id="rec-filter-area" aria-label="Filter by area">' + areaOpts + "</select>" +
                    "</div></div>" +
                    '<div id="rec-list"></div>'
                );
            },
            afterRender(root, data) {
                const listEl = root.querySelector("#rec-list");
                const subFilter = root.querySelector("#rec-filter-subject");
                const areaFilter = root.querySelector("#rec-filter-area");
                const posts = data.posts;

                function draw() {
                    const subj = subFilter.value;
                    const area = areaFilter.value;
                    const filtered = posts.filter((item) => {
                        const p = item.post;
                        if (subj && !(p.subjects || []).includes(subj)) return false;
                        if (area && p.area !== area) return false;
                        return true;
                    });

                    if (filtered.length === 0) {
                        listEl.innerHTML =
                            '<div class="empty-state"><h2>No matching posts found</h2>' +
                            "<p>Try clearing filters or updating your tutor profile preferences.</p></div>";
                        return;
                    }

                    listEl.innerHTML =
                        '<div class="card-stack">' +
                        filtered
                            .map((item) => {
                                const p = item.post;
                                const chips = (item.breakdown || [])
                                    .map((b) => '<span class="pill">' + esc(b.reason) + "</span>")
                                    .join(" ");
                                const actionHtml = item.applied
                                    ? '<span class="pill pill-accent">Applied</span>'
                                    : '<button type="button" class="btn btn-primary js-apply-btn" data-post-id="' + esc(p.id) + '">Apply</button>';

                                return (
                                    '<div class="card post-card">' +
                                    '<div style="display:flex; gap:14px; align-items:flex-start;">' +
                                    '<svg class="js-ring" width="44" height="44" data-score="' + esc(item.score) + '"></svg>' +
                                    "<div><strong>" + esc(p.title) + "</strong>" +
                                    '<div class="stat-label">' + esc((p.subjects || []).join(", ")) + " · " + esc(p.area) + " · " + esc(p.classLevel) + " (" + esc(p.medium) + ")</div>" +
                                    "<div><strong>" + esc(p.salary) + " BDT/month</strong> · " + esc(p.daysPerWeek) + " days/week</div>" +
                                    '<div class="chips">' + chips + "</div></div></div>" +
                                    "<div>" + actionHtml + "</div></div>"
                                );
                            })
                            .join("") +
                        "</div>";

                    listEl.querySelectorAll(".js-ring").forEach((svg) => {
                        global.App.motion.ring(svg, Number(svg.dataset.score));
                    });

                    listEl.querySelectorAll(".js-apply-btn").forEach((btn) => {
                        btn.addEventListener("click", async () => {
                            const postId = btn.dataset.postId;
                            const target = posts.find((x) => String(x.post.id) === postId);
                            btn.disabled = true;
                            btn.textContent = "Applying…";
                            try {
                                await global.Api.applications.apply(postId, { coverNote: "" });
                                if (target) {
                                    target.applied = true;
                                }
                                global.App.toast("Application submitted!", "success");
                                draw();
                            } catch (err) {
                                global.App.toast(err.message || "Could not apply to this post.", "error");
                                btn.disabled = false;
                                btn.textContent = "Apply";
                            }
                        });
                    });
                }

                subFilter.addEventListener("change", draw);
                areaFilter.addEventListener("change", draw);
                draw();
            }
        },
        applications: {
            title: "My Applications",
            load: () => global.Api.applications.mine(),
            render(apps) {
                if (!apps || apps.length === 0) {
                    return '<div class="empty-state"><h2>No applications yet</h2><p>Browse <a href="#recommended">recommended tuition</a> and apply to get started.</p></div>';
                }
                return (
                    '<div class="card-stack">' +
                    apps
                        .map((a) => {
                            const p = a.post || {};
                            return (
                                '<div class="card app-card">' +
                                "<div><strong>" + esc(p.title || "Tuition Post") + "</strong>" +
                                '<div class="stat-label">' + esc((p.subjects || []).join(", ")) + " · " + esc(p.area || "") + " · " + esc(p.salary || 0) + " BDT</div>" +
                                pipelineHtml(a.status) +
                                "</div>" +
                                (a.status === "APPLIED"
                                    ? '<button type="button" class="btn btn-danger js-withdraw-btn" data-id="' + esc(a.id) + '">Withdraw</button>'
                                    : "") +
                                "</div>"
                            );
                        })
                        .join("") +
                    "</div>"
                );
            },
            afterRender(root) {
                root.querySelectorAll(".js-withdraw-btn").forEach((btn) => {
                    btn.addEventListener("click", async () => {
                        const ok = await global.App.confirm(
                            "Withdraw application",
                            "Withdraw this application? You cannot re-apply to the same post.",
                            "Withdraw",
                            true
                        );
                        if (!ok) return;
                        try {
                            await global.Api.applications.withdraw(btn.dataset.id);
                            global.App.toast("Application withdrawn.", "success");
                            await global.App.refresh();
                        } catch (err) {
                            global.App.toast(err.message || "Could not withdraw application.", "error");
                        }
                    });
                });
            }
        },
        demos: {
            title: "Demo Sessions",
            async load() {
                try {
                    return await global.Api.demos.mine();
                } catch (err) {
                    if (err && err.status === 404) return [];
                    throw err;
                }
            },
            render(demos) {
                if (!demos || demos.length === 0) {
                    return '<div class="empty-state"><h2>No demo sessions scheduled</h2><p>Guardians schedule trial sessions after shortlisting your application.</p></div>';
                }
                return (
                    '<div class="card-stack">' +
                    demos
                        .map(
                            (d) =>
                                '<div class="card"><strong>' + esc(d.postTitle || "Demo Session") + "</strong>" +
                                '<div class="stat-label">Guardian: ' + esc(d.guardianName || "") + " (" + esc(d.guardianPhone || "N/A") + ")</div>" +
                                '<div class="stat-label">' + esc(global.DemoUi.format(d.scheduledAt)) + " · " + esc(d.mode) + " · " + esc(d.location) + "</div>" +
                                (d.notes ? '<div class="stat-label">Notes: ' + esc(d.notes) + "</div>" : "") +
                                '<button type="button" class="btn btn-secondary js-demo-details" data-id="' + esc(d.id) + '">Details</button>' +
                                "</div>"
                        )
                        .join("") +
                    "</div>"
                );
            },
            afterRender(root) { root.querySelectorAll(".js-demo-details").forEach((btn) => btn.onclick = () => global.DemoUi.open(btn.dataset.id, "TUTOR")); }
        },
        profile: {
            title: "My Profile",
            async load() {
                const [profile, catalog] = await Promise.all([
                    global.Api.profile.getTutor(),
                    global.Api.catalog.get()
                ]);
                return { profile, catalog };
            },
            render(data) {
                const p = data.profile;
                const cat = data.catalog || {};
                const checks = (name, all, selected) => {
                    const sel = new Set(selected || []);
                    return (
                        '<div class="checkbox-grid">' +
                        (all || [])
                            .map(
                                (val) =>
                                    '<label class="checkbox-item"><input type="checkbox" name="' +
                                    esc(name) +
                                    '" value="' +
                                    esc(val) +
                                    '"' +
                                    (sel.has(val) ? " checked" : "") +
                                    ">" +
                                    esc(val) +
                                    "</label>"
                            )
                            .join("") +
                        "</div>"
                    );
                };

                return (
                    '<form id="tutor-profile-form" class="card" style="max-width: 720px;" novalidate>' +
                    '<div class="toolbar"><h2>Completeness: ' + esc(p.completeness) + '%</h2>' +
                    (p.readyToApply ? '<span class="pill pill-accent">Ready to apply</span>' : '<span class="pill pill-warning">Incomplete</span>') +
                    "</div>" +
                    '<div class="field"><label for="tp-name">Full name</label><input id="tp-name" name="name" type="text" value="' + esc(p.name) + '"></div>' +
                    '<div class="field"><label for="tp-phone">Phone number</label><input id="tp-phone" name="phone" type="tel" value="' + esc(p.phone || "") + '"></div>' +
                    '<div class="field"><label for="tp-inst">Institution</label><input id="tp-inst" name="institution" type="text" required value="' + esc(p.institution || "") + '" placeholder="KUET / Khulna University"></div>' +
                    '<div class="field"><label for="tp-bio">Bio (optional)</label><textarea id="tp-bio" name="bio" rows="2">' + esc(p.bio || "") + "</textarea></div>" +
                    '<div class="field"><span class="field-label">Subjects</span>' + checks("subjects", cat.subjects, p.subjects) + "</div>" +
                    '<div class="field"><span class="field-label">Preferred Areas</span>' + checks("preferredAreas", cat.areas, p.preferredAreas) + "</div>" +
                    '<div class="field"><span class="field-label">Class Levels</span>' + checks("classLevels", cat.classLevels, p.classLevels) + "</div>" +
                    '<div class="field"><span class="field-label">Mediums</span>' + checks("mediums", cat.mediums, p.mediums) + "</div>" +
                    '<div class="filter-row" style="margin-bottom: 14px;">' +
                    '<div class="field" style="flex:1"><label for="tp-smin">Min salary (BDT)</label><input id="tp-smin" name="salaryMin" type="text" value="' + esc(p.salaryMin || "") + '" placeholder="4000"></div>' +
                    '<div class="field" style="flex:1"><label for="tp-smax">Max salary (BDT)</label><input id="tp-smax" name="salaryMax" type="text" value="' + esc(p.salaryMax || "") + '" placeholder="8000"></div>' +
                    "</div>" +
                    '<button id="tp-submit" type="submit" class="btn btn-primary">Save profile</button>' +
                    "</form>"
                );
            },
            afterRender(root) {
                const form = root.querySelector("#tutor-profile-form");
                const btn = root.querySelector("#tp-submit");
                const checked = (name) => Array.from(form.querySelectorAll('input[name="' + name + '"]:checked')).map((i) => i.value);

                form.addEventListener("submit", async (e) => {
                    e.preventDefault();
                    const sMin = Number(String(form.salaryMin.value).replace(/[^\d]/g, ""));
                    const sMax = Number(String(form.salaryMax.value).replace(/[^\d]/g, ""));
                    if (!sMin || sMin < 500 || !sMax || sMax < sMin) {
                        global.App.toast("Enter valid minimum and maximum salaries (min 500, max ≥ min).", "error");
                        return;
                    }

                    btn.disabled = true;
                    btn.textContent = "Saving…";
                    try {
                        await global.Api.profile.updateTutor({
                            name: form.name.value.trim(),
                            phone: form.phone.value.trim(),
                            institution: form.institution.value.trim(),
                            bio: form.bio.value.trim() || null,
                            subjects: checked("subjects"),
                            preferredAreas: checked("preferredAreas"),
                            classLevels: checked("classLevels"),
                            mediums: checked("mediums"),
                            salaryMin: form.salaryMin.value.trim(),
                            salaryMax: form.salaryMax.value.trim()
                        });
                        global.App.toast("Tutor profile saved.", "success");
                        await global.App.refresh();
                    } catch (err) {
                        global.App.toast(err.message || "Could not save tutor profile.", "error");
                    } finally {
                        btn.disabled = false;
                        btn.textContent = "Save profile";
                    }
                });
            }
        }
    };
})(window);
