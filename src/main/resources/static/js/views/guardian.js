(function (global) {
    "use strict";

    const esc = (v) => global.App.escapeHtml(v);

    function statusPill(status) {
        if (status === "OPEN" || status === "ACCEPTED") {
            return '<span class="pill pill-accent">' + esc(status) + "</span>";
        }
        if (status === "CLOSED" || status === "REJECTED" || status === "WITHDRAWN") {
            return '<span class="pill pill-danger">' + esc(status) + "</span>";
        }
        if (status === "IN_REVIEW" || status === "SHORTLISTED" || status === "DEMO_SCHEDULED") {
            return '<span class="pill pill-warning">' + esc(status) + "</span>";
        }
        return '<span class="pill">' + esc(status) + "</span>";
    }

    async function openPostFormSheet(existingPost) {
        const isEdit = Boolean(existingPost);
        global.App.openSheet(isEdit ? "Edit Tuition Post" : "Post Tuition", '<p class="stat-label">Loading catalog…</p>');
        let catalog;
        try {
            catalog = await global.Api.catalog.get();
        } catch (err) {
            global.App.openSheet(
                isEdit ? "Edit Tuition Post" : "Post Tuition",
                '<div class="error-state"><h2>Could not load options</h2><p>' + esc(err.message) + "</p></div>"
            );
            return;
        }

        const selectedSubjects = new Set(isEdit ? existingPost.subjects : []);
        const subjectsHtml = (catalog.subjects || [])
            .map(
                (s) =>
                    '<label class="checkbox-item"><input type="checkbox" name="subjects" value="' +
                    esc(s) +
                    '"' +
                    (selectedSubjects.has(s) ? " checked" : "") +
                    ">" +
                    esc(s) +
                    "</label>"
            )
            .join("");

        const areaOptions = (catalog.areas || [])
            .map(
                (a) =>
                    '<option value="' + esc(a) + '"' + (isEdit && existingPost.area === a ? " selected" : "") + ">" +
                    esc(a) +
                    "</option>"
            )
            .join("");

        const classOptions = (catalog.classLevels || [])
            .map(
                (c) =>
                    '<option value="' + esc(c) + '"' +
                    (isEdit && existingPost.classLevel === c ? " selected" : "") +
                    ">" +
                    esc(c) +
                    "</option>"
            )
            .join("");

        const mediumOptions = (catalog.mediums || [])
            .map(
                (m) =>
                    '<option value="' + esc(m) + '"' +
                    (isEdit && existingPost.medium === m ? " selected" : "") +
                    ">" +
                    esc(m) +
                    "</option>"
            )
            .join("");

        const html =
            '<form id="post-form" novalidate>' +
            '<div class="field"><label for="pf-title">Title</label>' +
            '<input id="pf-title" name="title" type="text" required value="' +
            esc(isEdit ? existingPost.title : "") +
            '" placeholder="Class 9 Math & Physics"></div>' +
            '<div class="field"><span class="field-label">Subjects</span><div class="checkbox-grid">' +
            subjectsHtml +
            "</div></div>" +
            '<div class="field"><label for="pf-area">Area</label><select id="pf-area" name="area">' +
            areaOptions +
            "</select></div>" +
            '<div class="field"><label for="pf-class">Class level</label><select id="pf-class" name="classLevel">' +
            classOptions +
            "</select></div>" +
            '<div class="field"><label for="pf-medium">Medium</label><select id="pf-medium" name="medium">' +
            mediumOptions +
            "</select></div>" +
            '<div class="field"><label for="pf-salary">Monthly salary (BDT)</label>' +
            '<input id="pf-salary" name="salary" type="text" required value="' +
            esc(isEdit ? existingPost.salary : "") +
            '" placeholder="5000"></div>' +
            '<div class="field"><label for="pf-days">Days per week (1–7)</label>' +
            '<input id="pf-days" name="daysPerWeek" type="number" min="1" max="7" required value="' +
            esc(isEdit ? existingPost.daysPerWeek : 4) +
            '"></div>' +
            '<div class="field"><label for="pf-desc">Description</label>' +
            '<textarea id="pf-desc" name="description" rows="3">' +
            esc(isEdit ? existingPost.description || "" : "") +
            "</textarea></div>" +
            '<div id="pf-radar"></div>' +
            '<button id="pf-submit" type="submit" class="btn btn-primary btn-full">' +
            (isEdit ? "Save changes" : "Publish tuition post") +
            "</button></form>";

        global.App.openSheet(isEdit ? "Edit Tuition Post" : "Post Tuition", html, (bodyEl) => {
            const form = bodyEl.querySelector("#post-form");
            const submitBtn = bodyEl.querySelector("#pf-submit");
            const radarEl = bodyEl.querySelector("#pf-radar");

            form.addEventListener("submit", async (e) => {
                e.preventDefault();
                const subjects = Array.from(form.querySelectorAll('input[name="subjects"]:checked')).map((i) => i.value);
                const payload = {
                    title: form.title.value.trim(),
                    subjects,
                    area: form.area.value,
                    classLevel: form.classLevel.value,
                    medium: form.medium.value,
                    salary: form.salary.value.trim(),
                    daysPerWeek: Number(form.daysPerWeek.value),
                    description: form.description.value.trim() || null
                };
                if (!payload.title || subjects.length === 0) {
                    global.App.toast("Please enter a title and select at least one subject.", "error");
                    return;
                }

                submitBtn.disabled = true;
                submitBtn.textContent = isEdit ? "Saving…" : "Publishing…";
                try {
                    if (isEdit) {
                        await global.Api.posts.update(existingPost.id, payload);
                        global.App.toast("Tuition post updated.", "success");
                        global.App.closeSheet();
                        await global.App.refresh();
                    } else {
                        const created = await global.Api.posts.create(payload);
                        global.App.motion.radar(radarEl, created.matchedTutorCount, created.matchedTutorInitials);
                        global.App.toast("Tuition post published!", "success");
                        submitBtn.classList.add("hidden");
                        await global.App.refresh();
                    }
                } catch (err) {
                    global.App.toast(err.message || "Could not save tuition post.", "error");
                } finally {
                    submitBtn.disabled = false;
                    submitBtn.textContent = isEdit ? "Save changes" : "Publish tuition post";
                }
            });
        });
    }

    function openScheduleDemoSheet(applicationId) {
        const html =
            '<form id="demo-form" novalidate>' +
            '<div class="field"><label for="df-at">Date & time</label>' +
            '<input id="df-at" name="scheduledAt" type="datetime-local" required></div>' +
            '<div class="field"><label for="df-mode">Mode</label>' +
            '<select id="df-mode" name="mode"><option value="IN_PERSON">In person</option><option value="ONLINE">Online</option></select></div>' +
            '<div class="field"><label for="df-loc">Location or meeting link</label>' +
            '<input id="df-loc" name="location" type="text" maxlength="200" required placeholder="Sonadanga Road 2 / Google Meet link"></div>' +
            '<div class="field"><label for="df-notes">Notes (optional)</label>' +
            '<textarea id="df-notes" name="notes" rows="2"></textarea></div>' +
            '<button id="df-submit" type="submit" class="btn btn-primary btn-full">Schedule demo</button>' +
            "</form>";

        global.App.openSheet("Schedule Demo Session", html, (bodyEl) => {
            const form = bodyEl.querySelector("#demo-form");
            const submitBtn = bodyEl.querySelector("#df-submit");
            form.addEventListener("submit", async (e) => {
                e.preventDefault();
                if (!form.scheduledAt.value || global.DemoUi.toInstant(form.scheduledAt.value) <= new Date() || !form.location.value.trim()) {
                    global.App.toast("Please enter a future date/time and location.", "error");
                    return;
                }
                submitBtn.disabled = true;
                submitBtn.textContent = "Scheduling…";
                try {
                    await global.Api.demos.schedule(applicationId, {
                        scheduledAt: global.DemoUi.toInstant(form.scheduledAt.value).toISOString(),
                        mode: form.mode.value,
                        location: form.location.value.trim(),
                        notes: form.notes.value.trim() || null
                    });
                    global.App.toast("Demo session scheduled.", "success");
                    global.App.closeSheet();
                    await global.App.refresh();
                } catch (err) {
                    global.App.toast(err.message || "Could not schedule demo.", "error");
                } finally {
                    submitBtn.disabled = false;
                    submitBtn.textContent = "Schedule demo";
                }
            });
        });
    }

    function openReviewSheet(postId, existingReview) {
        let selectedRating = existingReview ? existingReview.rating : 5;
        const starsHtml = [1, 2, 3, 4, 5]
            .map(
                (n) =>
                    '<button type="button" class="star-btn' +
                    (n <= selectedRating ? " selected" : "") +
                    '" data-rating="' +
                    n +
                    '">' +
                    n +
                    "</button>"
            )
            .join("");

        const html =
            '<form id="review-form" novalidate>' +
            '<div class="field"><span class="field-label">Rating (1–5)</span><div class="star-row">' +
            starsHtml +
            "</div></div>" +
            '<div class="field"><label for="rf-comment">Review comment</label>' +
            '<textarea id="rf-comment" name="comment" rows="3" maxlength="500" placeholder="Share how the tuition went…">' + esc(existingReview ? existingReview.comment || "" : "") + '</textarea></div>' +
            '<button id="rf-submit" type="submit" class="btn btn-primary btn-full">' + (existingReview ? "Save review" : "Submit review") + '</button>' +
            "</form>";

        global.App.openSheet(existingReview ? "Edit Review" : "Rate Tutor", html, (bodyEl) => {
            const stars = bodyEl.querySelectorAll(".star-btn");
            stars.forEach((btn) => {
                btn.addEventListener("click", () => {
                    selectedRating = Number(btn.dataset.rating);
                    stars.forEach((b) => b.classList.toggle("selected", Number(b.dataset.rating) <= selectedRating));
                });
            });

            const form = bodyEl.querySelector("#review-form");
            const submitBtn = bodyEl.querySelector("#rf-submit");
            form.addEventListener("submit", async (e) => {
                e.preventDefault();
                submitBtn.disabled = true;
                submitBtn.textContent = "Submitting…";
                try {
                    const payload = {
                        rating: selectedRating,
                        comment: form.comment.value.trim() || null
                    };
                    if (existingReview) await global.Api.reviews.update(existingReview.id, payload);
                    else await global.Api.reviews.create(postId, payload);
                    global.App.toast(existingReview ? "Review updated." : "Review submitted.", "success");
                    global.App.closeSheet();
                    await global.App.refresh();
                } catch (err) {
                    global.App.toast(err.message || "Could not submit review.", "error");
                } finally {
                    submitBtn.disabled = false;
                    submitBtn.textContent = existingReview ? "Save review" : "Submit review";
                }
            });
        });
    }

    function openApplicantSheet(app, post) {
        const tutor = app.tutor || {};
        const breakdownHtml = (app.liveBreakdown || [])
            .map((part) => '<span class="pill">' + esc(part.reason) + "</span>")
            .join(" ");

        let actionsHtml = "";
        if (post.status !== "FILLED" && post.status !== "CLOSED") {
            if (app.status === "APPLIED") {
                actionsHtml =
                    '<button id="app-shortlist-btn" type="button" class="btn btn-primary">Shortlist</button>' +
                    '<button id="app-reject-btn" type="button" class="btn btn-danger">Reject</button>';
            } else if (app.status === "SHORTLISTED") {
                actionsHtml =
                    '<button id="app-demo-btn" type="button" class="btn btn-primary">Schedule demo</button>' +
                    '<button id="app-accept-btn" type="button" class="btn btn-secondary">Accept tutor</button>' +
                    '<button id="app-reject-btn" type="button" class="btn btn-danger">Reject</button>';
            } else if (app.status === "DEMO_SCHEDULED") {
                actionsHtml =
                    '<button id="app-accept-btn" type="button" class="btn btn-primary">Accept tutor</button>' +
                    '<button id="app-reject-btn" type="button" class="btn btn-danger">Reject</button>';
            }
        }

        const html =
            '<div class="card-stack">' +
            "<div><strong>" + esc(tutor.name || "Tutor") + "</strong> " + statusPill(app.status) + "</div>" +
            '<div class="stat-label">Institution: ' + esc(tutor.institution || "Not listed") + "</div>" +
            '<div class="stat-label">Phone: ' + esc(tutor.phone || "Hidden until shortlisted") + "</div>" +
            '<div class="stat-label">Rating: ' + esc(tutor.ratingAvg || 0) + " (" + esc(tutor.ratingCount || 0) + " reviews)</div>" +
            '<div class="chips">' + breakdownHtml + "</div>" +
            '<div class="card"><div class="stat-label">Cover note</div><p>' +
            esc(app.coverNote || "No cover note provided.") +
            "</p></div>" +
            '<div class="filter-row">' + actionsHtml + "</div>" +
            '<section class="card"><h3>Latest tutor reviews</h3><div id="applicant-reviews" class="stat-label">Loading reviews…</div></section>' +
            "</div>";

        global.App.openSheet("Applicant Details", html, (bodyEl) => {
            const reviewsEl = bodyEl.querySelector("#applicant-reviews");
            if (tutor.id) {
                global.Api.reviews.forTutor(tutor.id).then((reviews) => {
                    if (!reviewsEl.isConnected) return;
                    reviewsEl.innerHTML = reviews.length ? reviews.slice(0, 5).map((review) =>
                        '<div class="review-item"><strong>' + esc(review.rating) + '/5</strong> · ' + esc(review.guardianName || "Guardian") +
                        '<div class="stat-label">' + esc(new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Dhaka", dateStyle: "medium" }).format(new Date(review.createdAt))) + '</div><p>' +
                        esc(review.comment || "No comment.") + '</p></div>').join("") : "No reviews yet.";
                }).catch((err) => { if (reviewsEl.isConnected) reviewsEl.textContent = err.message || "Could not load reviews."; });
            } else reviewsEl.textContent = "Reviews unavailable.";
            const shortlistBtn = bodyEl.querySelector("#app-shortlist-btn");
            if (shortlistBtn) {
                shortlistBtn.addEventListener("click", async () => {
                    shortlistBtn.disabled = true;
                    try {
                        await global.Api.applications.shortlist(app.id);
                        global.App.toast("Applicant shortlisted. Phone number is now visible.", "success");
                        global.App.closeSheet();
                        await global.App.refresh();
                    } catch (err) {
                        global.App.toast(err.message || "Could not shortlist applicant.", "error");
                        shortlistBtn.disabled = false;
                    }
                });
            }

            const demoBtn = bodyEl.querySelector("#app-demo-btn");
            if (demoBtn) {
                demoBtn.addEventListener("click", () => openScheduleDemoSheet(app.id));
            }

            const rejectBtn = bodyEl.querySelector("#app-reject-btn");
            if (rejectBtn) {
                rejectBtn.addEventListener("click", async () => {
                    const ok = await global.App.confirm(
                        "Reject applicant",
                        "Reject " + (tutor.name || "this tutor") + " for \"" + post.title + "\"?",
                        "Reject",
                        true
                    );
                    if (!ok) {
                        return;
                    }
                    try {
                        await global.Api.applications.reject(app.id);
                        global.App.toast("Applicant rejected.", "success");
                        global.App.closeSheet();
                        await global.App.refresh();
                    } catch (err) {
                        global.App.toast(err.message || "Could not reject applicant.", "error");
                    }
                });
            }

            const acceptBtn = bodyEl.querySelector("#app-accept-btn");
            if (acceptBtn) {
                acceptBtn.addEventListener("click", async () => {
                    const ok = await global.App.confirm(
                        "Accept tutor",
                        "Accept " + (tutor.name || "this tutor") + "? This will mark the post as FILLED and reject all other active applicants.",
                        "Accept tutor",
                        false
                    );
                    if (!ok) {
                        return;
                    }
                    try {
                        await global.Api.applications.accept(app.id);
                        global.App.toast("Tutor accepted! Post is now filled.", "success");
                        global.App.closeSheet();
                        await global.App.refresh();
                    } catch (err) {
                        global.App.toast(err.message || "Could not accept tutor.", "error");
                    }
                });
            }
        });
    }

    function renderPostsTable(items) {
        if (!items || items.length === 0) {
            return (
                '<div class="empty-state"><h2>No tuition posts yet</h2>' +
                '<p>Post a tuition request to match with verified tutors in Khulna.</p>' +
                '<button type="button" class="btn btn-primary js-new-post">Post Tuition</button></div>'
            );
        }
        const rows = items
            .map((item) => {
                const p = item.post;
                const canDelete = item.totalApplicants === 0;
                const canEdit = p.status === "OPEN" && item.totalApplicants === 0;
                return (
                    "<tr>" +
                    '<td><a href="#post/' + esc(p.id) + '"><strong>' + esc(p.title) + "</strong></a>" +
                    '<div class="stat-label">' + esc((p.subjects || []).join(", ")) + " · " + esc(p.area) + "</div></td>" +
                    "<td>" + esc(p.salary) + " BDT</td>" +
                    "<td>" + statusPill(p.status) + "</td>" +
                    "<td>" + esc(item.totalApplicants) + " (" + esc(item.newApplicants) + " new)</td>" +
                    '<td class="filter-row">' +
                    '<a class="btn btn-secondary" href="#post/' + esc(p.id) + '">View</a>' +
                    (canEdit ? '<button type="button" class="btn btn-ghost js-edit-post" data-id="' + esc(p.id) + '">Edit</button>' : "") +
                    (canDelete ? '<button type="button" class="btn btn-ghost js-delete-post" data-id="' + esc(p.id) + '">Delete</button>' : "") +
                    "</td></tr>"
                );
            })
            .join("");

        return (
            '<div class="table-wrap"><table>' +
            "<thead><tr><th>Post</th><th>Salary</th><th>Status</th><th>Applicants</th><th>Actions</th></tr></thead>" +
            "<tbody>" + rows + "</tbody></table></div>"
        );
    }

    function wirePostTableActions(root, items) {
        root.querySelectorAll(".js-new-post").forEach((btn) => {
            btn.addEventListener("click", () => openPostFormSheet(null));
        });
        root.querySelectorAll(".js-edit-post").forEach((btn) => {
            btn.addEventListener("click", () => {
                const found = (items || []).find((i) => String(i.post.id) === btn.dataset.id);
                if (found) {
                    openPostFormSheet(found.post);
                }
            });
        });
        root.querySelectorAll(".js-delete-post").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const found = (items || []).find((i) => String(i.post.id) === btn.dataset.id);
                const title = found ? found.post.title : "this post";
                const ok = await global.App.confirm("Delete tuition post", "Delete \"" + title + "\"? This cannot be undone.", "Delete", true);
                if (!ok) {
                    return;
                }
                try {
                    await global.Api.posts.remove(btn.dataset.id);
                    global.App.toast("Tuition post deleted.", "success");
                    await global.App.refresh();
                } catch (err) {
                    global.App.toast(err.message || "Could not delete post.", "error");
                }
            });
        });
    }

    global.Views = global.Views || {};
    global.Views.GUARDIAN = {
        dashboard: {
            title: "Guardian Dashboard",
            load: () => global.Api.posts.mine(),
            render(items) {
                const list = items || [];
                const openCount = list.filter((i) => i.post.status === "OPEN" || i.post.status === "IN_REVIEW").length;
                const totalApps = list.reduce((sum, i) => sum + (i.totalApplicants || 0), 0);
                const newApps = list.reduce((sum, i) => sum + (i.newApplicants || 0), 0);

                return (
                    '<div class="toolbar"><h2>Overview</h2><button type="button" class="btn btn-primary js-new-post">Post Tuition</button></div>' +
                    '<div class="stats-grid">' +
                    '<div class="card"><div class="stat-label">Total Posts</div><div class="stat-value" id="g-total-posts">' + list.length + "</div></div>" +
                    '<div class="card"><div class="stat-label">Active Posts</div><div class="stat-value" id="g-open-posts">' + openCount + "</div></div>" +
                    '<div class="card"><div class="stat-label">Total Applicants</div><div class="stat-value" id="g-total-apps">' + totalApps + '</div><svg id="g-spark" width="120" height="28"></svg></div>' +
                    '<div class="card"><div class="stat-label">New Applicants</div><div class="stat-value" id="g-new-apps">' + newApps + "</div></div>" +
                    "</div>" +
                    renderPostsTable(list)
                );
            },
            afterRender(root, items) {
                const list = items || [];
                const openCount = list.filter((i) => i.post.status === "OPEN" || i.post.status === "IN_REVIEW").length;
                const totalApps = list.reduce((sum, i) => sum + (i.totalApplicants || 0), 0);
                const newApps = list.reduce((sum, i) => sum + (i.newApplicants || 0), 0);
                global.App.motion.countUp(root.querySelector("#g-total-posts"), list.length);
                global.App.motion.countUp(root.querySelector("#g-open-posts"), openCount);
                global.App.motion.countUp(root.querySelector("#g-total-apps"), totalApps);
                global.App.motion.countUp(root.querySelector("#g-new-apps"), newApps);
                global.App.motion.spark(root.querySelector("#g-spark"), list.map((i) => i.totalApplicants || 0));
                wirePostTableActions(root, list);
            }
        },
        posts: {
            title: "My Posts",
            load: () => global.Api.posts.mine(),
            render(items) {
                return (
                    '<div class="toolbar"><h2>My Tuition Posts</h2><button type="button" class="btn btn-primary js-new-post">Post Tuition</button></div>' +
                    renderPostsTable(items || [])
                );
            },
            afterRender(root, items) {
                wirePostTableActions(root, items || []);
            }
        },
        post: {
            title: "Post Details",
            async load(params) {
                const [post, applicants] = await Promise.all([
                    global.Api.posts.get(params.id),
                    global.Api.applications.forPost(params.id)
                ]);
                const accepted = (applicants || []).find((a) => a.id === post.acceptedApplicationId);
                const reviews = post.reviewed && accepted ? await global.Api.reviews.forTutor(accepted.tutor.id) : [];
                return { post, applicants: applicants || [], review: reviews.find((r) => r.postId === post.id) || null, activeTab: "NEW" };
            },
            render(data) {
                const p = data.post;
                const apps = data.applicants;
                const canEdit = p.status === "OPEN" && apps.length === 0;
                const canClose = p.status === "OPEN" || p.status === "IN_REVIEW";
                const canDelete = apps.length === 0;
                const canReview = p.status === "FILLED" && !p.reviewed;
                const acceptedBadge = p.acceptedTutorName
                    ? '<span class="pill pill-accent">Accepted: ' + esc(p.acceptedTutorName) + "</span>"
                    : "";
                const reviewedBadge = p.reviewed
                    ? '<span class="pill">Reviewed</span>'
                    : "";

                return (
                    '<div class="card card-stack" style="margin-bottom: 16px;">' +
                    '<div class="toolbar"><div><h2>' + esc(p.title) + "</h2>" + statusPill(p.status) + " " + acceptedBadge + " " + reviewedBadge + "</div>" +
                    '<div class="filter-row">' +
                    (canEdit ? '<button id="pd-edit" type="button" class="btn btn-secondary">Edit</button>' : "") +
                    (canClose ? '<button id="pd-close" type="button" class="btn btn-secondary">Close post</button>' : "") +
                    (canDelete ? '<button id="pd-delete" type="button" class="btn btn-danger">Delete</button>' : "") +
                    (canReview ? '<button id="pd-review" type="button" class="btn btn-primary">Leave review</button>' : "") +
                    (data.review ? '<button id="pd-edit-review" type="button" class="btn btn-secondary">Edit review</button>' +
                        '<button id="pd-delete-review" type="button" class="btn btn-danger">Delete review</button>' : "") +
                    "</div></div>" +
                    '<div class="stat-label">' + esc((p.subjects || []).join(", ")) + " · " + esc(p.area) + " · " + esc(p.classLevel) + " (" + esc(p.medium) + ")</div>" +
                    "<div><strong>" + esc(p.salary) + " BDT/month</strong> · " + esc(p.daysPerWeek) + " days/week</div>" +
                    (p.description ? "<p>" + esc(p.description) + "</p>" : "") +
                    (data.review ? '<div class="card review-item"><strong>Your review: ' + esc(data.review.rating) + '/5</strong><p>' +
                        esc(data.review.comment || "No comment.") + '</p></div>' : "") +
                    "</div>" +
                    '<div class="tabs" role="tablist">' +
                    '<button type="button" class="tab-btn active" data-tab="NEW">New</button>' +
                    '<button type="button" class="tab-btn" data-tab="SHORTLISTED">Shortlisted</button>' +
                    '<button type="button" class="tab-btn" data-tab="DEMO">Demo</button>' +
                    '<button type="button" class="tab-btn" data-tab="DECIDED">Decided</button>' +
                    "</div>" +
                    '<div id="pd-applicants"></div>'
                );
            },
            afterRender(root, data) {
                const p = data.post;
                const apps = data.applicants;
                const listEl = root.querySelector("#pd-applicants");

                function matchesTab(app, tab) {
                    if (tab === "NEW") return app.status === "APPLIED";
                    if (tab === "SHORTLISTED") return app.status === "SHORTLISTED";
                    if (tab === "DEMO") return app.status === "DEMO_SCHEDULED";
                    return app.status === "ACCEPTED" || app.status === "REJECTED" || app.status === "WITHDRAWN";
                }

                function drawTab(tab) {
                    const filtered = apps.filter((a) => matchesTab(a, tab));
                    if (filtered.length === 0) {
                        listEl.innerHTML = '<div class="empty-state"><h2>No applicants in this stage</h2></div>';
                        return;
                    }
                    listEl.innerHTML =
                        '<div class="card-stack">' +
                        filtered
                            .map((a) => {
                                const t = a.tutor || {};
                                return (
                                    '<div class="card post-card">' +
                                    "<div><strong>" + esc(t.name || "Tutor") + "</strong> " + statusPill(a.status) +
                                    '<div class="stat-label">' + esc(t.institution || "") + " · Phone: " + esc(t.phone || "Masked") + "</div>" +
                                    '<div class="chips">' +
                                    (a.liveBreakdown || []).map((b) => '<span class="pill">' + esc(b.reason) + "</span>").join(" ") +
                                    "</div></div>" +
                                    '<div class="filter-row">' +
                                    '<div><div class="stat-label">Match ' + esc(a.liveMatchScore) + "%</div>" +
                                    '<div class="match-bar-track"><div class="match-bar-fill" style="width:' + esc(a.liveMatchScore) + '%"></div></div></div>' +
                                    '<button type="button" class="btn btn-secondary js-view-app" data-app-id="' + esc(a.id) + '">Review</button>' +
                                    "</div></div>"
                                );
                            })
                            .join("") +
                        "</div>";

                    listEl.querySelectorAll(".js-view-app").forEach((btn) => {
                        btn.addEventListener("click", () => {
                            const found = apps.find((a) => String(a.id) === btn.dataset.appId);
                            if (found) {
                                openApplicantSheet(found, p);
                            }
                        });
                    });
                }

                drawTab("NEW");
                root.querySelectorAll(".tab-btn").forEach((tabBtn) => {
                    tabBtn.addEventListener("click", () => {
                        root.querySelectorAll(".tab-btn").forEach((b) => b.classList.remove("active"));
                        tabBtn.classList.add("active");
                        drawTab(tabBtn.dataset.tab);
                    });
                });

                const editBtn = root.querySelector("#pd-edit");
                if (editBtn) editBtn.addEventListener("click", () => openPostFormSheet(p));

                const closeBtn = root.querySelector("#pd-close");
                if (closeBtn) {
                    closeBtn.addEventListener("click", async () => {
                        const ok = await global.App.confirm("Close post", "Close \"" + p.title + "\"? Tutors will no longer see it.", "Close post", false);
                        if (!ok) return;
                        try {
                            await global.Api.posts.close(p.id);
                            global.App.toast("Post closed.", "success");
                            await global.App.refresh();
                        } catch (err) {
                            global.App.toast(err.message || "Could not close post.", "error");
                        }
                    });
                }

                const delBtn = root.querySelector("#pd-delete");
                if (delBtn) {
                    delBtn.addEventListener("click", async () => {
                        const ok = await global.App.confirm("Delete post", "Delete \"" + p.title + "\"? This cannot be undone.", "Delete", true);
                        if (!ok) return;
                        try {
                            await global.Api.posts.remove(p.id);
                            global.App.toast("Post deleted.", "success");
                            global.App.go("posts");
                        } catch (err) {
                            global.App.toast(err.message || "Could not delete post.", "error");
                        }
                    });
                }

                const revBtn = root.querySelector("#pd-review");
                if (revBtn) revBtn.addEventListener("click", () => openReviewSheet(p.id));
                const editReview = root.querySelector("#pd-edit-review");
                if (editReview) editReview.addEventListener("click", () => openReviewSheet(p.id, data.review));
                const deleteReview = root.querySelector("#pd-delete-review");
                if (deleteReview) deleteReview.addEventListener("click", async () => {
                    if (!await global.App.confirm("Delete your review", "Delete your review for this tutor? This updates their public rating and you can submit a new review later.", "Delete review", true)) return;
                    deleteReview.disabled = true;
                    try { await global.Api.reviews.remove(data.review.id); global.App.toast("Review deleted.", "success"); await global.App.refresh(); }
                    catch (err) { global.App.toast(err.message || "Could not delete review.", "error"); deleteReview.disabled = false; }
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
                    return '<div class="empty-state"><h2>No demo sessions scheduled</h2><p>Shortlist an applicant to schedule a trial session.</p></div>';
                }
                return (
                    '<div class="card-stack">' +
                    demos
                        .map(
                            (d) =>
                                '<div class="card"><strong>' + esc(d.postTitle || "Demo Session") + "</strong> " +
                                '<div class="stat-label">Tutor: ' + esc(d.tutorName || "") + " (" + esc(d.tutorPhone || "N/A") + ")</div>" +
                                '<div class="stat-label">' + esc(global.DemoUi.format(d.scheduledAt)) + " · " + esc(d.mode) + " · " + esc(d.location) + "</div>" +
                                (d.notes ? '<div class="stat-label">Notes: ' + esc(d.notes) + "</div>" : "") +
                                '<button type="button" class="btn btn-secondary js-demo-details" data-id="' + esc(d.id) + '">Details</button>' +
                                "</div>"
                        )
                        .join("") +
                    "</div>"
                );
            },
            afterRender(root) { root.querySelectorAll(".js-demo-details").forEach((btn) => btn.onclick = () => global.DemoUi.open(btn.dataset.id, "GUARDIAN")); }
        },
        settings: {
            title: "Settings",
            async load() {
                const [profile, catalog] = await Promise.all([
                    global.Api.profile.getGuardian(),
                    global.Api.catalog.get()
                ]);
                return { profile, catalog };
            },
            render(data) {
                const p = data.profile;
                const areas = (data.catalog && data.catalog.areas) || [];
                const areaOptions =
                    '<option value="">Select home area…</option>' +
                    areas
                        .map((a) => '<option value="' + esc(a) + '"' + (p.homeArea === a ? " selected" : "") + ">" + esc(a) + "</option>")
                        .join("");

                return (
                    '<form id="guardian-settings-form" class="card" style="max-width: 560px;" novalidate>' +
                    '<div class="field"><label for="gs-name">Full name</label><input id="gs-name" name="name" type="text" value="' + esc(p.name) + '"></div>' +
                    '<div class="field"><label for="gs-phone">Phone number</label><input id="gs-phone" name="phone" type="tel" value="' + esc(p.phone || "") + '"></div>' +
                    '<div class="field"><label for="gs-area">Home area</label><select id="gs-area" name="homeArea">' + areaOptions + "</select></div>" +
                    '<div class="field"><label for="gs-addr">Address line</label><input id="gs-addr" name="addressLine" type="text" value="' + esc(p.addressLine || "") + '"></div>' +
                    '<button id="gs-submit" type="submit" class="btn btn-primary">Save settings</button>' +
                    "</form>"
                );
            },
            afterRender(root) {
                const form = root.querySelector("#guardian-settings-form");
                const btn = root.querySelector("#gs-submit");
                form.addEventListener("submit", async (e) => {
                    e.preventDefault();
                    btn.disabled = true;
                    btn.textContent = "Saving…";
                    try {
                        await global.Api.profile.updateGuardian({
                            name: form.name.value.trim(),
                            phone: form.phone.value.trim(),
                            homeArea: form.homeArea.value || null,
                            addressLine: form.addressLine.value.trim() || null
                        });
                        global.App.toast("Settings saved.", "success");
                        await global.App.refresh();
                    } catch (err) {
                        global.App.toast(err.message || "Could not save settings.", "error");
                    } finally {
                        btn.disabled = false;
                        btn.textContent = "Save settings";
                    }
                });
            }
        }
    };
})(window);
