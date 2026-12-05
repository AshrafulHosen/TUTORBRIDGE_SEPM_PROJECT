(function (global) {
    "use strict";

    const TOKEN_KEY = "tb_token";
    let memToken = null;

    try {
        memToken = global.sessionStorage.getItem(TOKEN_KEY);
    } catch (_) {
        memToken = null;
    }

    class ApiError extends Error {
        constructor(status, message, errors) {
            super(message);
            this.name = "ApiError";
            this.status = status;
            this.errors = errors || {};
        }
    }

    function getToken() {
        return memToken;
    }

    function setToken(token) {
        memToken = token || null;
        try {
            if (memToken) {
                global.sessionStorage.setItem(TOKEN_KEY, memToken);
            } else {
                global.sessionStorage.removeItem(TOKEN_KEY);
            }
        } catch (_) {
            // Ignore storage errors in restricted contexts
        }
    }

    function clearToken() {
        setToken(null);
    }

    function buildQuery(params) {
        if (!params) {
            return "";
        }
        const entries = Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== "");
        if (entries.length === 0) {
            return "";
        }
        const qs = new URLSearchParams();
        for (const [k, v] of entries) {
            qs.append(k, String(v));
        }
        return "?" + qs.toString();
    }

    async function request(method, path, body) {
        const hadToken = Boolean(memToken);
        const headers = { Accept: "application/json" };
        if (memToken) {
            headers.Authorization = "Bearer " + memToken;
        }
        const options = { method, headers };
        if (body !== undefined && body !== null) {
            headers["Content-Type"] = "application/json";
            options.body = JSON.stringify(body);
        }

        let response;
        try {
            response = await global.fetch(path, options);
        } catch (_) {
            throw new ApiError(0, "Unable to reach the server. Check your connection and try again.", {});
        }

        if (response.status === 204) {
            return null;
        }

        const contentType = response.headers.get("content-type") || "";
        let data = null;
        if (contentType.includes("json")) {
            try {
                data = await response.json();
            } catch (_) {
                data = null;
            }
        }

        if (!response.ok) {
            if (response.status === 401 && hadToken) {
                clearToken();
                const next = encodeURIComponent(global.location.pathname + global.location.hash);
                global.location.replace("/login.html?expired=1&next=" + next);
            }
            const detail = (data && (data.detail || data.message || data.title))
                || "Something went wrong. Please try again.";
            const errors = (data && data.errors) || {};
            throw new ApiError(response.status, detail, errors);
        }

        return data;
    }

    const Api = {
        ApiError,
        getToken,
        setToken,
        clearToken,
        auth: {
            register: (payload) => request("POST", "/api/auth/register", payload),
            login: (payload) => request("POST", "/api/auth/login", payload),
            logout: () => request("POST", "/api/auth/logout"),
            me: () => request("GET", "/api/auth/me")
        },
        catalog: {
            get: () => request("GET", "/api/catalog")
        },
        profile: {
            getTutor: () => request("GET", "/api/tutors/me/profile"),
            updateTutor: (payload) => request("PUT", "/api/tutors/me/profile", payload),
            getGuardian: () => request("GET", "/api/guardians/me/profile"),
            updateGuardian: (payload) => request("PUT", "/api/guardians/me/profile", payload),
            getTutorCard: (id) => request("GET", "/api/tutors/" + encodeURIComponent(id))
        },
        posts: {
            create: (payload) => request("POST", "/api/posts", payload),
            mine: () => request("GET", "/api/posts/mine"),
            get: (id) => request("GET", "/api/posts/" + encodeURIComponent(id)),
            update: (id, payload) => request("PUT", "/api/posts/" + encodeURIComponent(id), payload),
            close: (id) => request("PATCH", "/api/posts/" + encodeURIComponent(id) + "/close"),
            remove: (id) => request("DELETE", "/api/posts/" + encodeURIComponent(id)),
            browse: (params) => request("GET", "/api/posts" + buildQuery(params)),
            recommended: () => request("GET", "/api/posts/recommended")
        },
        applications: {
            apply: (postId, payload) => request("POST", "/api/posts/" + encodeURIComponent(postId) + "/applications", payload),
            forPost: (postId, status) => request(
                "GET",
                "/api/posts/" + encodeURIComponent(postId) + "/applications" + buildQuery({ status })
            ),
            mine: () => request("GET", "/api/applications/mine"),
            shortlist: (id) => request("POST", "/api/applications/" + encodeURIComponent(id) + "/shortlist"),
            reject: (id) => request("POST", "/api/applications/" + encodeURIComponent(id) + "/reject"),
            accept: (id) => request("POST", "/api/applications/" + encodeURIComponent(id) + "/accept"),
            withdraw: (id) => request("POST", "/api/applications/" + encodeURIComponent(id) + "/withdraw")
        },
        demos: {
            schedule: (appId, payload) => request("POST", "/api/applications/" + encodeURIComponent(appId) + "/demo", payload),
            mine: () => request("GET", "/api/demos/mine"),
            get: (id) => request("GET", "/api/demos/" + encodeURIComponent(id)),
            reschedule: (id, payload) => request("PUT", "/api/demos/" + encodeURIComponent(id), payload),
            cancel: (id) => request("DELETE", "/api/demos/" + encodeURIComponent(id))
        },
        reviews: {
            create: (postId, payload) => request("POST", "/api/posts/" + encodeURIComponent(postId) + "/review", payload),
            forTutor: (tutorId) => request("GET", "/api/tutors/" + encodeURIComponent(tutorId) + "/reviews"),
            update: (id, payload) => request("PUT", "/api/reviews/" + encodeURIComponent(id), payload),
            remove: (id) => request("DELETE", "/api/reviews/" + encodeURIComponent(id))
        },
        notifications: {
            list: () => request("GET", "/api/notifications"),
            readAll: () => request("POST", "/api/notifications/read-all")
        },
        admin: {
            stats: () => request("GET", "/api/admin/stats"),
            users: (params) => request("GET", "/api/admin/users" + buildQuery(params)),
            verifyUser: (id) => request("POST", "/api/admin/users/" + encodeURIComponent(id) + "/verify"),
            suspendUser: (id) => request("POST", "/api/admin/users/" + encodeURIComponent(id) + "/suspend"),
            restoreUser: (id) => request("POST", "/api/admin/users/" + encodeURIComponent(id) + "/restore"),
            posts: (params) => request("GET", "/api/admin/posts" + buildQuery(params)),
            audit: (params) => request("GET", "/api/admin/audit" + buildQuery(params))
        }
    };

    global.Api = Api;
    global.ApiError = ApiError;
})(window);
