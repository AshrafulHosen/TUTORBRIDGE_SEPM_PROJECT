(function (global) {
    "use strict";

    global.Views = global.Views || {
        GUARDIAN: {},
        TUTOR: {},
        ADMIN: {}
    };

    const NAV_CONFIG = {
        GUARDIAN: [
            { id: "dashboard", label: "Dashboard" },
            { id: "posts", label: "My Posts" },
            { id: "demos", label: "Demo Sessions" },
            { id: "settings", label: "Settings" }
        ],
        TUTOR: [
            { id: "recommended", label: "Recommended" },
            { id: "applications", label: "My Applications" },
            { id: "demos", label: "Demo Sessions" },
            { id: "profile", label: "My Profile" }
        ],
        ADMIN: [
            { id: "overview", label: "Overview" },
            { id: "users", label: "Users" },
            { id: "posts", label: "Tuition Posts" },
            { id: "audit", label: "Audit Log" }
        ]
    };

    const state = {
        user: null,
        currentView: null,
        currentParams: null,
        lastFocus: null,
        lastUnreadCount: 0,
        notifTimer: null
    };

    const reducedMotion = () =>
        Boolean(global.matchMedia && global.matchMedia("(prefers-reduced-motion: reduce)").matches);

    function escapeHtml(value) {
        return String(value == null ? "" : value)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;")
            .replace(/'/g, "&#39;");
    }

    function delay(ms) {
        return new Promise((resolve) => global.setTimeout(resolve, ms));
    }

    function toast(message, kind) {
        const region = document.getElementById("toast-region");
        if (!region) {
            return;
        }
        const el = document.createElement("div");
        el.className = "toast" + (kind ? " toast-" + kind : "");
        el.textContent = message;
        region.appendChild(el);
        global.setTimeout(() => {
            el.remove();
        }, 4000);
    }

    function getFocusable(container) {
        return Array.from(
            container.querySelectorAll(
                'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
            )
        );
    }

    function trapFocus(panel, event) {
        if (event.key !== "Tab") {
            return;
        }
        const focusable = getFocusable(panel);
        if (focusable.length === 0) {
            event.preventDefault();
            return;
        }
        const first = focusable[0];
        const last = focusable[focusable.length - 1];
        if (event.shiftKey && document.activeElement === first) {
            event.preventDefault();
            last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
            event.preventDefault();
            first.focus();
        }
    }

    function openSheet(title, contentHtml, onMount) {
        const backdrop = document.getElementById("sheet-backdrop");
        const panel = document.getElementById("sheet-panel");
        const titleEl = document.getElementById("sheet-title");
        const bodyEl = document.getElementById("sheet-body");

        if (backdrop.classList.contains("hidden")) {
            state.lastFocus = document.activeElement;
        }
        titleEl.textContent = title || "Details";
        bodyEl.innerHTML = contentHtml || "";
        backdrop.classList.remove("hidden");
        backdrop.setAttribute("aria-hidden", "false");
        if (typeof onMount === "function") {
            onMount(bodyEl);
        }
        const focusable = getFocusable(panel);
        (focusable[0] || panel).focus();
    }

    function closeSheet() {
        const backdrop = document.getElementById("sheet-backdrop");
        if (backdrop.classList.contains("hidden")) {
            return;
        }
        backdrop.classList.add("hidden");
        backdrop.setAttribute("aria-hidden", "true");
        document.getElementById("sheet-body").innerHTML = "";
        if (state.lastFocus && typeof state.lastFocus.focus === "function") {
            state.lastFocus.focus();
            state.lastFocus = null;
        }
    }

    function confirmDialog(title, message, confirmLabel, dangerous) {
        return new Promise((resolve) => {
            const backdrop = document.getElementById("dialog-backdrop");
            const panel = document.getElementById("dialog-panel");
            const titleEl = document.getElementById("dialog-title");
            const msgEl = document.getElementById("dialog-message");
            const cancelBtn = document.getElementById("dialog-cancel-btn");
            const confirmBtn = document.getElementById("dialog-confirm-btn");

            const prevFocus = document.activeElement;
            titleEl.textContent = title || "Confirm";
            msgEl.textContent = message || "Are you sure?";
            confirmBtn.textContent = confirmLabel || "Confirm";
            confirmBtn.className = dangerous ? "btn btn-danger" : "btn btn-primary";

            backdrop.classList.remove("hidden");
            backdrop.setAttribute("aria-hidden", "false");
            cancelBtn.focus();

            function finish(result) {
                backdrop.classList.add("hidden");
                backdrop.setAttribute("aria-hidden", "true");
                cancelBtn.removeEventListener("click", onCancel);
                confirmBtn.removeEventListener("click", onConfirm);
                backdrop.removeEventListener("click", onBackdrop);
                document.removeEventListener("keydown", onKey);
                if (prevFocus && typeof prevFocus.focus === "function") {
                    prevFocus.focus();
                }
                resolve(result);
            }

            function onCancel() { finish(false); }
            function onConfirm() { finish(true); }
            function onBackdrop(e) { if (e.target === backdrop) { finish(false); } }
            function onKey(e) {
                if (e.key === "Escape") {
                    e.preventDefault();
                    finish(false);
                } else {
                    trapFocus(panel, e);
                }
            }

            cancelBtn.addEventListener("click", onCancel);
            confirmBtn.addEventListener("click", onConfirm);
            backdrop.addEventListener("click", onBackdrop);
            document.addEventListener("keydown", onKey);
        });
    }

    const motion = {
        countUp(el, target) {
            if (!el) {
                return;
            }
            const end = Number(target) || 0;
            if (reducedMotion()) {
                el.textContent = String(end);
                return;
            }
            const duration = 450;
            const start = performance.now();
            function tick(now) {
                const progress = Math.min(1, (now - start) / duration);
                el.textContent = String(Math.round(end * progress));
                if (progress < 1) {
                    global.requestAnimationFrame(tick);
                }
            }
            global.requestAnimationFrame(tick);
        },
        spark(svgEl, values) {
            if (!svgEl || !Array.isArray(values) || values.length === 0) {
                return;
            }
            const width = 120;
            const height = 28;
            const max = Math.max(1, ...values);
            const step = values.length > 1 ? width / (values.length - 1) : width;
            const points = values.map((v, i) => {
                const x = (i * step).toFixed(1);
                const y = (height - (v / max) * (height - 4) - 2).toFixed(1);
                return x + "," + y;
            }).join(" ");
            svgEl.setAttribute("viewBox", "0 0 " + width + " " + height);
            svgEl.innerHTML = '<polyline fill="none" stroke="var(--accent)" stroke-width="2" points="' + points + '"/>';
        },
        ring(svgEl, pct) {
            if (!svgEl) {
                return;
            }
            const clamped = Math.max(0, Math.min(100, Number(pct) || 0));
            const r = 18;
            const c = 2 * Math.PI * r;
            const offset = c - (clamped / 100) * c;
            svgEl.setAttribute("viewBox", "0 0 44 44");
            svgEl.innerHTML =
                '<circle cx="22" cy="22" r="' + r + '" fill="none" stroke="var(--border)" stroke-width="4"/>' +
                '<circle cx="22" cy="22" r="' + r + '" fill="none" stroke="var(--accent)" stroke-width="4" ' +
                'stroke-dasharray="' + c.toFixed(1) + '" stroke-dashoffset="' + offset.toFixed(1) + '" ' +
                'transform="rotate(-90 22 22)"/>' +
                '<text x="22" y="26" text-anchor="middle" font-size="11" font-weight="600" fill="var(--text)">' +
                clamped + "</text>";
        },
        radar(containerEl, count, initials) {
            if (!containerEl) {
                return;
            }
            const badges = (initials || [])
                .map((init) => '<span class="badge">' + escapeHtml(init) + "</span>")
                .join(" ");
            containerEl.innerHTML =
                '<div class="card"><strong>' + escapeHtml(count) +
                " matching tutor(s) notified</strong><div>" + badges + "</div></div>";
        },
        flashRow(el) {
            if (!el || reducedMotion()) {
                return;
            }
            el.classList.remove("row-flash");
            void el.offsetWidth;
            el.classList.add("row-flash");
        }
    };

    function skeletonHtml() {
        return (
            '<div class="skeleton-stack" aria-busy="true" aria-label="Loading">' +
            '<div class="skeleton skeleton-title"></div>' +
            '<div class="skeleton skeleton-card"></div>' +
            '<div class="skeleton skeleton-card"></div>' +
            "</div>"
        );
    }

    function renderNavigation(role) {
        const navList = document.getElementById("nav-list");
        const items = NAV_CONFIG[role] || [];
        navList.innerHTML = items
            .map(
                (item) =>
                    '<button type="button" class="nav-item" data-view="' +
                    escapeHtml(item.id) +
                    '">' +
                    escapeHtml(item.label) +
                    "</button>"
            )
            .join("");

        navList.querySelectorAll(".nav-item").forEach((btn) => {
            btn.addEventListener("click", () => {
                document.querySelector(".sidebar").classList.remove("open");
                global.location.hash = "#" + btn.dataset.view;
            });
        });
    }

    function updateActiveNav(viewId) {
        document.querySelectorAll("#nav-list .nav-item").forEach((btn) => {
            const active = btn.dataset.view === viewId;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-current", active ? "page" : "false");
        });
    }

    function parseHash(role) {
        const raw = (global.location.hash || "").replace(/^#/, "").trim();
        const items = NAV_CONFIG[role] || [];
        const fallback = items.length > 0 ? items[0].id : "dashboard";
        if (!raw) {
            return { view: fallback, params: {} };
        }
        const parts = raw.split("/");
        const view = parts[0] || fallback;
        const id = parts[1] ? decodeURIComponent(parts[1]) : null;
        return { view, params: { id } };
    }

    async function renderView(viewId, params, withSkeleton) {
        const role = state.user.role;
        const roleViews = global.Views[role] || {};
        const fallback = (NAV_CONFIG[role] && NAV_CONFIG[role][0].id) || "dashboard";
        const targetView = roleViews[viewId] ? viewId : fallback;
        const def = roleViews[targetView];

        state.currentView = targetView;
        state.currentParams = params || {};
        updateActiveNav(targetView);

        const titleEl = document.getElementById("page-title");
        const root = document.getElementById("view-root");
        titleEl.textContent = (def && def.title) || "Dashboard";

        if (!def) {
            root.innerHTML = '<div class="empty-state"><h2>View not available</h2></div>';
            return;
        }

        if (withSkeleton) {
            root.innerHTML = skeletonHtml();
        }

        try {
            const loadPromise = typeof def.load === "function" ? def.load(state.currentParams, state.user) : Promise.resolve(null);
            const [data] = withSkeleton
                ? await Promise.all([loadPromise, delay(280)])
                : [await loadPromise];

            root.innerHTML = "";
            const wrapper = document.createElement("div");
            if (!reducedMotion()) {
                wrapper.className = "view-enter";
            }
            const rendered = def.render(data, state.currentParams, state.user);
            if (typeof rendered === "string") {
                wrapper.innerHTML = rendered;
            } else if (rendered instanceof Node) {
                wrapper.appendChild(rendered);
            }
            root.appendChild(wrapper);
            if (typeof def.afterRender === "function") {
                def.afterRender(wrapper, data, state.currentParams, state.user);
            }
        } catch (err) {
            root.innerHTML =
                '<div class="error-state">' +
                "<h2>Could not load this view</h2>" +
                "<p>" + escapeHtml((err && err.message) || "Please try again.") + "</p>" +
                '<button id="retry-view-btn" type="button" class="btn btn-primary">Try again</button>' +
                "</div>";
            const retryBtn = document.getElementById("retry-view-btn");
            if (retryBtn) {
                retryBtn.addEventListener("click", () => renderView(targetView, state.currentParams, true));
            }
        }
    }

    function go(viewId, params) {
        const hash = params && params.id ? "#" + viewId + "/" + encodeURIComponent(params.id) : "#" + viewId;
        if (global.location.hash !== hash) {
            global.location.hash = hash;
        } else {
            renderView(viewId, params, true);
        }
    }

    function refresh() {
        if (state.currentView) {
            return renderView(state.currentView, state.currentParams, false);
        }
        return Promise.resolve();
    }

    async function pollNotifications() {
        const bellBtn = document.getElementById("notif-bell-btn");
        const badge = document.getElementById("notif-badge");
        if (!bellBtn || !badge || !global.Api.getToken()) {
            return;
        }
        try {
            const data = await global.Api.notifications.list();
            const unread = Number(data && data.unreadCount) || 0;
            badge.textContent = String(unread);
            badge.classList.toggle("hidden", unread === 0);
            if (unread > state.lastUnreadCount && !reducedMotion()) {
                bellBtn.classList.remove("bell-ring");
                void bellBtn.offsetWidth;
                bellBtn.classList.add("bell-ring");
            }
            state.lastUnreadCount = unread;
        } catch (_) {
            // Notifications endpoint may not be active yet; ignore polling errors silently
        }
    }

    async function openNotificationsSheet() {
        openSheet("Notifications", '<p class="stat-label">Loading notifications…</p>');
        try {
            const data = await global.Api.notifications.list();
            const items = (data && data.items) || [];
            const html =
                '<div class="toolbar">' +
                '<span class="stat-label">' + escapeHtml((data && data.unreadCount) || 0) + " unread</span>" +
                '<button id="notif-read-all-btn" type="button" class="btn btn-secondary">Mark all as read</button>' +
                "</div>" +
                (items.length === 0
                    ? '<div class="empty-state"><h2>All caught up</h2><p>No notifications yet.</p></div>'
                    : '<div class="card-stack">' +
                      items
                          .map(
                              (item) =>
                                  '<button type="button" class="notif-item ' +
                                  (item.read ? "" : "unread") +
                                  '" data-link="' +
                                  escapeHtml(item.link || "") +
                                  '">' +
                                  "<div>" + escapeHtml(item.message) + "</div>" +
                                  '<div class="stat-label">' + escapeHtml(item.createdAt || "") + "</div>" +
                                  "</button>"
                          )
                          .join("") +
                      "</div>");

            openSheet("Notifications", html, (bodyEl) => {
                const readAllBtn = bodyEl.querySelector("#notif-read-all-btn");
                if (readAllBtn) {
                    readAllBtn.addEventListener("click", async () => {
                        try {
                            await global.Api.notifications.readAll();
                            state.lastUnreadCount = 0;
                            const badge = document.getElementById("notif-badge");
                            if (badge) {
                                badge.textContent = "0";
                                badge.classList.add("hidden");
                            }
                            bodyEl.querySelectorAll(".notif-item.unread").forEach((el) => el.classList.remove("unread"));
                            toast("All notifications marked as read.", "success");
                        } catch (err) {
                            toast(err.message || "Could not mark notifications as read.", "error");
                        }
                    });
                }
                bodyEl.querySelectorAll(".notif-item").forEach((btn) => {
                    btn.addEventListener("click", () => {
                        const link = btn.dataset.link;
                        closeSheet();
                        if (link && link.startsWith("#")) {
                            global.location.hash = link;
                        }
                    });
                });
            });
        } catch (err) {
            openSheet(
                "Notifications",
                '<div class="error-state"><h2>Could not load notifications</h2><p>' +
                    escapeHtml(err.message || "Please try again.") +
                    "</p></div>"
            );
        }
    }

    function setupGlobalEvents() {
        document.getElementById("sheet-close-btn").addEventListener("click", closeSheet);
        document.getElementById("sheet-backdrop").addEventListener("click", (e) => {
            if (e.target.id === "sheet-backdrop") {
                closeSheet();
            }
        });
        document.addEventListener("keydown", (e) => {
            const sheetBackdrop = document.getElementById("sheet-backdrop");
            if (!sheetBackdrop.classList.contains("hidden")) {
                if (e.key === "Escape") {
                    e.preventDefault();
                    closeSheet();
                } else {
                    trapFocus(document.getElementById("sheet-panel"), e);
                }
            }
        });

        const mobileBtn = document.getElementById("mobile-nav-btn");
        mobileBtn.addEventListener("click", () => {
            const sidebar = document.querySelector(".sidebar");
            const open = sidebar.classList.toggle("open");
            mobileBtn.setAttribute("aria-expanded", String(open));
        });

        document.getElementById("notif-bell-btn").addEventListener("click", openNotificationsSheet);

        document.getElementById("sign-out-btn").addEventListener("click", async () => {
            const ok = await confirmDialog("Sign out", "Sign out of your TutorBridge session?", "Sign out", false);
            if (!ok) {
                return;
            }
            try {
                await global.Api.auth.logout();
            } catch (_) {
                // Clear token locally even if already expired
            }
            global.Api.clearToken();
            global.location.replace("/login.html");
        });

        global.addEventListener("hashchange", () => {
            if (!state.user) {
                return;
            }
            const { view, params } = parseHash(state.user.role);
            renderView(view, params, true);
        });
    }

    async function boot() {
        if (!global.Api.getToken()) {
            global.location.replace("/login.html");
            return;
        }

        setupGlobalEvents();

        try {
            const user = await global.Api.auth.me();
            state.user = user;
            document.getElementById("user-name").textContent = user.name;
            document.getElementById("user-role").textContent = user.role;
            renderNavigation(user.role);

            const { view, params } = parseHash(user.role);
            await renderView(view, params, true);
            pollNotifications();
            state.notifTimer = global.setInterval(pollNotifications, 30000);
        } catch (err) {
            if (err && err.status === 401) {
                return;
            }
            document.getElementById("view-root").innerHTML =
                '<div class="error-state"><h2>Unable to start TutorBridge</h2><p>' +
                escapeHtml((err && err.message) || "Please sign in again.") +
                '</p><a class="btn btn-primary" href="/login.html">Go to Sign in</a></div>';
        }
    }

    global.App = {
        go,
        refresh,
        toast,
        openSheet,
        closeSheet,
        confirm: confirmDialog,
        motion,
        escapeHtml,
        getUser: () => state.user
    };

    boot();
})(window);
