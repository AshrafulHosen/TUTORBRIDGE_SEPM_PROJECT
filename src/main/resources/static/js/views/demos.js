(function (global) {
    "use strict";
    const esc = (value) => global.App.escapeHtml(value);

    const dhaka = new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Dhaka", year: "numeric", month: "2-digit",
        day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23" });
    function localInput(iso) {
        const parts = Object.fromEntries(dhaka.formatToParts(new Date(iso)).map((part) => [part.type, part.value]));
        return parts.year + "-" + parts.month + "-" + parts.day + "T" + parts.hour + ":" + parts.minute;
    }
    function toInstant(value) { return new Date(value + "+06:00"); }
    function format(iso) { return dhaka.format(new Date(iso)) + " (Asia/Dhaka)"; }
    function icsText(value) {
        return String(value || "").replace(/\\/g, "\\\\").replace(/\r?\n/g, "\\n")
            .replace(/;/g, "\\;").replace(/,/g, "\\,");
    }
    function icsDate(date) { return new Date(date).toISOString().replace(/[-:]/g, "").replace(/\.\d{3}/, ""); }
    function downloadCalendar(demo) {
        const start = new Date(demo.scheduledAt), end = new Date(start.getTime() + 60 * 60 * 1000);
        const contents = ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//TutorBridge//Demo Sessions//EN", "BEGIN:VEVENT",
            "UID:tutorbridge-demo-" + demo.id + "@tutorbridge.local", "DTSTAMP:" + icsDate(new Date()),
            "DTSTART:" + icsDate(start), "DTEND:" + icsDate(end),
            "SUMMARY:" + icsText("TutorBridge demo · " + demo.postTitle),
            "DESCRIPTION:" + icsText("Guardian: " + demo.guardianName + " | Tutor: " + demo.tutorName + (demo.notes ? " | " + demo.notes : "")),
            "LOCATION:" + icsText(demo.location), "END:VEVENT", "END:VCALENDAR", ""].join("\r\n");
        const url = URL.createObjectURL(new Blob([contents], { type: "text/calendar;charset=utf-8" }));
        const link = document.createElement("a");
        link.href = url; link.download = "tutorbridge-demo-" + demo.id + ".ics";
        document.body.appendChild(link); link.click(); link.remove();
        global.setTimeout(() => URL.revokeObjectURL(url), 1000);
    }
    function locationLink(demo) {
        const location = String(demo.location || "");
        let url;
        if (demo.mode === "ONLINE" && /^https?:\/\//i.test(location)) {
            try { const parsed = new URL(location); if (["http:", "https:"].includes(parsed.protocol)) url = parsed.href; } catch (_) { /* Use map search instead. */ }
        }
        if (!url && demo.mode === "IN_PERSON") url = "https://www.google.com/maps/search/?api=1&query=" + encodeURIComponent(location);
        return url ? '<a href="' + esc(url) + '" target="_blank" rel="noopener noreferrer">' +
            (demo.mode === "ONLINE" ? "Open meeting link" : "Open in Maps") + '</a>' : "";
    }
    function details(demo, role) {
        const otherName = role === "GUARDIAN" ? demo.tutorName : demo.guardianName;
        const phone = role === "GUARDIAN" ? demo.tutorPhone : demo.guardianPhone;
        const phoneLink = phone ? '<a href="tel:' + esc(String(phone).replace(/[^+\d]/g, "")) + '">' + esc(phone) + '</a>' : "Not available";
        return '<div class="card-stack"><div class="card"><h3>' + esc(demo.postTitle) + '</h3><p>' + esc(demo.postClassLevel) + ' · ' + esc(demo.postMedium) +
            ' · ' + esc(demo.postArea) + '</p><p><strong>' + esc(demo.postSalary) + ' BDT/month</strong> · ' + esc(demo.postStatus) + '</p></div>' +
            '<div class="card"><p><strong>When:</strong> ' + esc(format(demo.scheduledAt)) + '</p><p><strong>Mode:</strong> ' + esc(demo.mode) +
            '</p><p><strong>Location:</strong> ' + esc(demo.location) + ' ' + locationLink(demo) + '</p><p><strong>' +
            (role === "GUARDIAN" ? "Tutor" : "Guardian") + ':</strong> ' + esc(otherName) + ' · ' + phoneLink + '</p>' +
            (demo.notes ? '<p><strong>Notes:</strong> ' + esc(demo.notes) + '</p>' : "") + '</div><div class="filter-row">' +
            '<button class="btn btn-secondary" type="button" id="demo-calendar">Add to calendar (.ics)</button>' +
            (role === "GUARDIAN" && demo.postStatus !== "FILLED" ? '<button class="btn btn-primary" type="button" id="demo-reschedule">Reschedule</button>' +
                '<button class="btn btn-danger" type="button" id="demo-cancel">Cancel demo</button>' : "") + '</div></div>';
    }
    function reschedule(demo) {
        const html = '<form id="demo-reschedule-form"><div class="field"><label for="reschedule-at">Date & time</label>' +
            '<input id="reschedule-at" name="scheduledAt" type="datetime-local" min="' + esc(localInput(new Date())) + '" value="' +
            esc(localInput(demo.scheduledAt)) + '" required></div><div class="field"><label for="reschedule-mode">Mode</label>' +
            '<select id="reschedule-mode" name="mode"><option value="IN_PERSON"' + (demo.mode === "IN_PERSON" ? " selected" : "") +
            '>In person</option><option value="ONLINE"' + (demo.mode === "ONLINE" ? " selected" : "") + '>Online</option></select></div>' +
            '<div class="field"><label for="reschedule-location">Location or meeting link</label><input id="reschedule-location" name="location" maxlength="200" value="' +
            esc(demo.location) + '" required></div><div class="field"><label for="reschedule-notes">Notes</label>' +
            '<textarea id="reschedule-notes" name="notes" maxlength="500">' + esc(demo.notes || "") + '</textarea></div>' +
            '<button class="btn btn-primary btn-full" type="submit">Save new time</button></form>';
        global.App.openSheet("Reschedule Demo", html, (body) => {
            const form = body.querySelector("#demo-reschedule-form");
            form.addEventListener("submit", async (event) => {
                event.preventDefault();
                const at = toInstant(form.elements.scheduledAt.value);
                if (!Number.isFinite(at.getTime()) || at <= new Date() || !form.elements.location.value.trim()) {
                    global.App.toast("Choose a future time and enter a location.", "error"); return;
                }
                const button = form.querySelector('button[type="submit"]'); button.disabled = true;
                try {
                    await global.Api.demos.reschedule(demo.id, { scheduledAt: at.toISOString(), mode: form.elements.mode.value,
                        location: form.elements.location.value.trim(), notes: form.elements.notes.value.trim() || null });
                    global.App.toast("Demo rescheduled.", "success"); global.App.closeSheet(); await global.App.refresh();
                } catch (err) { global.App.toast(err.message || "Could not reschedule demo.", "error"); button.disabled = false; }
            });
        });
    }
    async function open(id, role) {
        global.App.openSheet("Demo Session", '<p class="stat-label">Loading demo details…</p>');
        try {
            const demo = await global.Api.demos.get(id);
            global.App.openSheet("Demo Session", details(demo, role), (body) => {
                body.querySelector("#demo-calendar").onclick = () => downloadCalendar(demo);
                const edit = body.querySelector("#demo-reschedule"), cancel = body.querySelector("#demo-cancel");
                if (edit) edit.onclick = () => reschedule(demo);
                if (cancel) cancel.onclick = async () => {
                    if (!await global.App.confirm("Cancel demo", 'Cancel the demo for "' + demo.postTitle + '"? The application will return to SHORTLISTED.', "Cancel demo", true)) return;
                    cancel.disabled = true;
                    try { await global.Api.demos.cancel(demo.id); global.App.toast("Demo cancelled.", "success"); global.App.closeSheet(); await global.App.refresh(); }
                    catch (err) { global.App.toast(err.message || "Could not cancel demo.", "error"); cancel.disabled = false; }
                };
            });
        } catch (err) { global.App.openSheet("Demo Session", '<div class="error-state"><h2>Could not load demo</h2><p>' + esc(err.message) + '</p></div>'); }
    }
    global.DemoUi = { open, format, toInstant };
})(window);
