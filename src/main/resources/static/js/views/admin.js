(function (global) {
    "use strict";
    const esc = (v) => global.App.escapeHtml(v);
    const items = (page) => (page && page.content) || [];
    const meta = (page) => (page && (page.page || page)) || {};
    const when = (v) => v ? new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Dhaka", dateStyle: "medium", timeStyle: "short" }).format(new Date(v)) : "—";

    function pill(v) {
        const kind = ["ACTIVE", "OPEN", "FILLED", true].includes(v) ? "pill-accent" :
            ["SUSPENDED", "CLOSED"].includes(v) ? "pill-danger" : "pill-warning";
        return '<span class="pill ' + kind + '">' + esc(v === true ? "Verified" : v === false ? "Pending" : v) + '</span>';
    }
    function pager(page) {
        const info = meta(page);
        if (info.totalPages <= 1) return "";
        return '<div class="filter-row admin-pager"><button class="btn btn-secondary js-prev" type="button"' + (info.number === 0 ? " disabled" : "") +
            '>Previous</button><span class="stat-label">Page ' + (info.number + 1) + ' of ' + info.totalPages +
            '</span><button class="btn btn-secondary js-next" type="button"' + (info.number >= info.totalPages - 1 ? " disabled" : "") + '>Next</button></div>';
    }
    function wirePager(root, page, load) {
        const prev = root.querySelector(".js-prev"), next = root.querySelector(".js-next");
        if (prev) prev.onclick = () => load(meta(page).number - 1);
        if (next) next.onclick = () => load(meta(page).number + 1);
    }
    function userTable(users) {
        if (!users.length) return '<div class="empty-state"><h2>No users found</h2></div>';
        return '<div class="table-wrap"><table><thead><tr><th>User</th><th>Role</th><th>Status</th><th>Verified</th><th>Joined</th><th>Actions</th></tr></thead><tbody>' +
            users.map((u) => '<tr data-user-id="' + esc(u.id) + '"><td><strong>' + esc(u.name) + '</strong><div class="stat-label">' + esc(u.email) +
                '</div></td><td>' + esc(u.role) + '</td><td>' + pill(u.status) + '</td><td>' + (u.role === "TUTOR" ? pill(u.verified) : "—") +
                '</td><td>' + esc(when(u.createdAt)) + '</td><td class="filter-row">' +
                (u.role === "TUTOR" && u.verified === false ? '<button class="btn btn-primary js-user-action" type="button" data-action="verify" data-id="' + u.id + '">Verify</button>' : "") +
                (u.role !== "ADMIN" ? '<button class="btn ' + (u.status === "SUSPENDED" ? "btn-secondary" : "btn-danger") +
                    ' js-user-action" type="button" data-action="' + (u.status === "SUSPENDED" ? "restore" : "suspend") + '" data-id="' + u.id + '">' +
                    (u.status === "SUSPENDED" ? "Restore" : "Suspend") + '</button>' : "") + '</td></tr>').join("") + '</tbody></table></div>';
    }
    function wireUserActions(root, users, redraw) {
        root.querySelectorAll(".js-user-action").forEach((btn) => btn.onclick = async () => {
            const user = users.find((u) => String(u.id) === btn.dataset.id);
            if (!user) return;
            const action = btn.dataset.action;
            const message = action === "suspend" ? 'Suspend ' + user.name + ' (' + user.email + ')? They will be unable to sign in and their active listings will be hidden until restored.' :
                action === "restore" ? 'Restore ' + user.name + ' (' + user.email + ')? They will be able to sign in again.' :
                    'Verify tutor ' + user.name + ' (' + user.email + ')? This makes their verified status visible.';
            if (!await global.App.confirm(action[0].toUpperCase() + action.slice(1) + " user", message,
                action[0].toUpperCase() + action.slice(1), action === "suspend")) return;
            btn.disabled = true;
            try {
                Object.assign(user, action === "verify" ? await global.Api.admin.verifyUser(user.id) :
                    action === "suspend" ? await global.Api.admin.suspendUser(user.id) : await global.Api.admin.restoreUser(user.id));
                redraw();
                global.App.motion.flashRow(root.querySelector('[data-user-id="' + user.id + '"]'));
                global.App.toast("User " + (action === "verify" ? "verified" : action === "suspend" ? "suspended" : "restored") + ".", "success");
            } catch (err) { btn.disabled = false; global.App.toast(err.message || "Could not update user.", "error"); }
        });
    }
    function chart(days) {
        const max = Math.max(1, ...days.map((d) => Number(d.count) || 0));
        return '<div class="activity-chart" role="list" aria-label="Applications over the last 14 days">' + days.map((d, i) =>
            '<div class="activity-column" role="listitem" tabindex="0" data-tip="' + esc((i === days.length - 1 ? "Today" : d.date) + ": " + d.count + " applications") +
            '" aria-label="' + esc(d.date + ": " + d.count + " applications") + '"><span class="activity-bar" style="height:' +
            Math.max(3, Math.round(Number(d.count || 0) / max * 100)) + '%"></span><span class="activity-date">' + esc(d.date.slice(5)) + '</span></div>').join("") +
            '</div><div class="activity-tooltip" aria-hidden="true"></div>';
    }
    function wireChart(root) {
        const tooltip = root.querySelector(".activity-tooltip");
        root.querySelectorAll(".activity-column").forEach((column) => {
            const show = () => { tooltip.textContent = column.dataset.tip; tooltip.classList.add("visible"); };
            const hide = () => tooltip.classList.remove("visible");
            column.addEventListener("pointerenter", show); column.addEventListener("focus", show);
            column.addEventListener("pointerleave", hide); column.addEventListener("blur", hide);
        });
    }
    global.Views = global.Views || {};
    global.Views.ADMIN = {
        overview: {
            title: "Admin Overview",
            async load() { const [stats, queue] = await Promise.all([global.Api.admin.stats(), global.Api.admin.users({ pending: true, size: 5 })]); return { stats, queue }; },
            render({ stats, queue }) {
                const users = stats.usersByRole || {}, posts = stats.postsByStatus || {};
                const totalPosts = Object.values(posts).reduce((n, v) => n + Number(v || 0), 0);
                const cards = [["Users", Object.values(users).reduce((n, v) => n + Number(v || 0), 0)], ["Tutors", users.TUTOR || 0],
                    ["Guardians", users.GUARDIAN || 0], ["Posts", totalPosts], ["Fill rate", Number(stats.fillRate || 0) + "%"],
                    ["Pending verification", stats.pendingTutorVerifications || 0]];
                return '<div class="stats-grid">' + cards.map(([label, value], i) => '<div class="card"><div class="stat-label">' + esc(label) +
                    '</div><div class="stat-value" data-value="' + esc(value) + '">' + esc(value) + '</div>' +
                    (i === 3 ? '<svg id="admin-spark" width="120" height="28" aria-label="Recent applications"></svg>' : "") + '</div>').join("") + '</div>' +
                    '<div class="admin-panels"><section class="card"><h2>Applications · last 14 days</h2>' + chart(stats.applicationsPerDay || []) +
                    '</section><section class="card"><h2>Posts by status</h2>' + Object.entries(posts).map(([status, n]) =>
                        '<div class="status-bar-row"><span>' + esc(status) + '</span><div class="status-bar-track"><div class="status-bar-fill" style="width:' +
                        (totalPosts ? Math.round(Number(n) / totalPosts * 100) : 0) + '%"></div></div><strong>' + esc(n) + '</strong></div>').join("") +
                    '</section></div><section class="card" id="verification-queue"><div class="toolbar"><h2>Verification queue</h2><a class="btn btn-secondary" href="#users">All users</a></div><div id="queue-list">' +
                    userTable(items(queue)) + '</div></section>';
            },
            afterRender(root, { stats, queue }) {
                root.querySelectorAll("[data-value]").forEach((el) => { if (/^\d+$/.test(el.dataset.value)) global.App.motion.countUp(el, Number(el.dataset.value)); });
                global.App.motion.spark(root.querySelector("#admin-spark"), (stats.applicationsPerDay || []).map((d) => d.count));
                wireChart(root);
                const list = root.querySelector("#queue-list"), users = items(queue);
                function draw() { list.innerHTML = userTable(users); wireUserActions(list, users, () => {
                    draw(); global.setTimeout(() => global.App.refresh(), 700);
                }); }
                draw();
            }
        },
        users: {
            title: "Users",
            load: () => global.Api.admin.users({ page: 0, size: 20 }),
            render(page) { return '<div class="toolbar"><h2>User Directory</h2><span class="stat-label js-user-count">' + esc(meta(page).totalElements || 0) +
                ' users</span></div><div class="filter-row admin-filters"><input id="admin-search" type="search" placeholder="Search name or email" aria-label="Search users">' +
                '<select id="admin-role" aria-label="Filter role"><option value="">All roles</option><option value="TUTOR">Tutors</option><option value="GUARDIAN">Guardians</option><option value="ADMIN">Admins</option></select>' +
                '<label><input id="admin-pending" type="checkbox"> Pending verification only</label></div><div id="admin-users-status" class="stat-label" role="status" aria-live="polite"></div><div id="admin-users-list"></div>'; },
            afterRender(root, firstPage) {
                const list = root.querySelector("#admin-users-list"), search = root.querySelector("#admin-search"),
                    role = root.querySelector("#admin-role"), pending = root.querySelector("#admin-pending");
                let timer, sequence = 0;
                function draw(page) { const users = items(page), count = meta(page).totalElements || 0;
                    root.querySelector(".js-user-count").textContent = count + (count === 1 ? " user" : " users");
                    list.innerHTML = userTable(users) + pager(page);
                    wireUserActions(list, users, () => draw(page)); wirePager(list, page, load); }
                async function load(number) { const current = ++sequence; list.setAttribute("aria-busy", "true");
                    root.querySelector("#admin-users-status").textContent = "Loading users…";
                    try { const page = await global.Api.admin.users({
                    q: search.value.trim(), role: role.value || null, pending: pending.checked || null, page: number, size: 20
                }); if (current === sequence) draw(page); } catch (err) { if (current === sequence) global.App.toast(err.message, "error"); }
                    finally { if (current === sequence) { list.removeAttribute("aria-busy"); root.querySelector("#admin-users-status").textContent = ""; } } }
                search.addEventListener("input", () => { clearTimeout(timer); timer = setTimeout(() => load(0), 300); });
                role.addEventListener("change", () => load(0)); pending.addEventListener("change", () => load(0)); draw(firstPage);
            }
        },
        posts: {
            title: "Tuition Posts", load: () => global.Api.admin.posts({ page: 0, size: 20 }),
            render(page) { return '<div class="toolbar"><h2>All Tuition Posts</h2><span class="stat-label">' + esc(meta(page).totalElements || 0) + ' posts</span></div><div id="admin-post-list"></div>'; },
            afterRender(root, firstPage) {
                const list = root.querySelector("#admin-post-list");
                function draw(page) { const rows = items(page); list.innerHTML = rows.length ?
                    '<div class="table-wrap"><table><thead><tr><th>Post</th><th>Guardian</th><th>Area</th><th>Status</th><th>Created</th></tr></thead><tbody>' +
                    rows.map((p) => '<tr><td><strong>' + esc(p.title) + '</strong><div class="stat-label">#' + esc(p.id) + '</div></td><td>' + esc(p.guardianName) +
                        '</td><td>' + esc(p.area) + '</td><td>' + pill(p.status) + '</td><td>' + esc(when(p.createdAt)) + '</td></tr>').join("") + '</tbody></table></div>' :
                    '<div class="empty-state"><h2>No posts found</h2></div>'; list.innerHTML += pager(page); wirePager(list, page, load); }
                async function load(n) { try { draw(await global.Api.admin.posts({ page: n, size: 20 })); } catch (err) { global.App.toast(err.message, "error"); } }
                draw(firstPage);
            }
        },
        audit: {
            title: "Audit Log", load: () => global.Api.admin.audit({ page: 0, size: 20 }),
            render() { return '<div class="toolbar"><h2>Audit Trail</h2></div><div id="admin-audit-list"></div>'; },
            afterRender(root, firstPage) {
                const list = root.querySelector("#admin-audit-list");
                function draw(page) { const rows = items(page); list.innerHTML = rows.length ?
                    '<div class="table-wrap"><table><thead><tr><th>When</th><th>Admin</th><th>Action</th><th>Target</th><th>Details</th></tr></thead><tbody>' +
                    rows.map((a) => '<tr><td>' + esc(when(a.createdAt)) + '</td><td>' + esc(a.adminName) + '</td><td>' + esc(a.action) +
                        '</td><td>' + esc(a.targetType) + ' #' + esc(a.targetId || "—") + '</td><td>' + esc(a.details || "—") + '</td></tr>').join("") +
                    '</tbody></table></div>' : '<div class="empty-state"><h2>No audit entries yet</h2></div>';
                    list.innerHTML += pager(page); wirePager(list, page, load); }
                async function load(n) { try { draw(await global.Api.admin.audit({ page: n, size: 20 })); } catch (err) { global.App.toast(err.message, "error"); } }
                draw(firstPage);
            }
        }
    };
})(window);
