(function () {
    "use strict";

    function setupPasswordToggles() {
        document.querySelectorAll(".password-toggle").forEach((btn) => {
            btn.addEventListener("click", () => {
                const input = document.getElementById(btn.dataset.toggleFor);
                if (!input) {
                    return;
                }
                const showing = input.type === "text";
                input.type = showing ? "password" : "text";
                btn.textContent = showing ? "Show" : "Hide";
                btn.setAttribute("aria-label", showing ? "Show password" : "Hide password");
            });
        });
    }

    function clearErrors(form) {
        form.querySelectorAll(".field-error").forEach((el) => {
            el.textContent = "";
        });
        const banner = document.getElementById("auth-error");
        if (banner) {
            banner.textContent = "";
            banner.classList.add("hidden");
        }
    }

    function showBannerError(message) {
        const banner = document.getElementById("auth-error");
        if (banner) {
            banner.textContent = message;
            banner.classList.remove("hidden");
        }
    }

    function showFieldErrors(errors) {
        for (const [field, msg] of Object.entries(errors || {})) {
            const el = document.getElementById("err-" + field);
            if (el) {
                el.textContent = msg;
            }
        }
    }

    function safeNextUrl() {
        const params = new URLSearchParams(window.location.search);
        const next = params.get("next");
        if (next && next.startsWith("/") && !next.startsWith("//")) {
            return next;
        }
        return "/index.html";
    }

    function initLogin() {
        const form = document.getElementById("login-form");
        if (!form) {
            return;
        }

        const params = new URLSearchParams(window.location.search);
        if (params.get("expired") === "1") {
            const banner = document.getElementById("auth-banner");
            if (banner) {
                banner.textContent = "Your session has expired. Please sign in again.";
                banner.classList.remove("hidden");
            }
        }

        const submitBtn = document.getElementById("login-submit");

        form.addEventListener("submit", async (e) => {
            e.preventDefault();
            clearErrors(form);

            const email = form.email.value.trim();
            const password = form.password.value;
            const localErrors = {};

            if (!email || !email.includes("@")) {
                localErrors.email = "Enter a valid email address.";
            }
            if (!password) {
                localErrors.password = "Password is required.";
            }
            if (Object.keys(localErrors).length > 0) {
                showFieldErrors(localErrors);
                return;
            }

            submitBtn.disabled = true;
            submitBtn.textContent = "Signing in…";
            try {
                const res = await window.Api.auth.login({ email, password });
                window.Api.setToken(res.token);
                window.location.replace(safeNextUrl());
            } catch (err) {
                showBannerError(err.message || "Sign in failed.");
                showFieldErrors(err.errors);
            } finally {
                submitBtn.disabled = false;
                submitBtn.textContent = "Sign in";
            }
        });
    }

    function updatePasswordHints(value) {
        const lenEl = document.getElementById("hint-length");
        const letterEl = document.getElementById("hint-letter");
        const digitEl = document.getElementById("hint-digit");
        if (!lenEl || !letterEl || !digitEl) {
            return;
        }
        lenEl.classList.toggle("met", value.length >= 8 && value.length <= 72);
        letterEl.classList.toggle("met", /[A-Za-z]/.test(value));
        digitEl.classList.toggle("met", /\d/.test(value));
    }

    function initRegister() {
        const form = document.getElementById("register-form");
        if (!form) {
            return;
        }

        const passwordInput = document.getElementById("reg-password");
        passwordInput.addEventListener("input", () => updatePasswordHints(passwordInput.value));

        const submitBtn = document.getElementById("register-submit");

        form.addEventListener("submit", async (e) => {
            e.preventDefault();
            clearErrors(form);

            const name = form.name.value.trim();
            const email = form.email.value.trim();
            const phone = form.phone.value.trim();
            const password = form.password.value;
            const roleInput = form.querySelector('input[name="role"]:checked');
            const role = roleInput ? roleInput.value : "GUARDIAN";

            const localErrors = {};
            if (!name) {
                localErrors.name = "Full name is required.";
            }
            if (!email || !email.includes("@")) {
                localErrors.email = "Enter a valid email address.";
            }
            if (!phone) {
                localErrors.phone = "Phone number is required.";
            }
            if (password.length < 8 || password.length > 72 || !/[A-Za-z]/.test(password) || !/\d/.test(password)) {
                localErrors.password = "Use 8–72 characters with at least one letter and one digit.";
            }

            if (Object.keys(localErrors).length > 0) {
                showFieldErrors(localErrors);
                return;
            }

            submitBtn.disabled = true;
            submitBtn.textContent = "Creating account…";
            try {
                const res = await window.Api.auth.register({ name, email, password, phone, role });
                window.Api.setToken(res.token);
                const dest = role === "TUTOR" ? "/index.html#profile" : "/index.html";
                window.location.replace(dest);
            } catch (err) {
                showBannerError(err.message || "Registration failed.");
                showFieldErrors(err.errors);
            } finally {
                submitBtn.disabled = false;
                submitBtn.textContent = "Create account";
            }
        });
    }

    setupPasswordToggles();
    initLogin();
    initRegister();
})();
