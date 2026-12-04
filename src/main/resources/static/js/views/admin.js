(function (global) {
    "use strict";

    global.Views = global.Views || {};
    global.Views.ADMIN = {
        overview: {
            title: "Admin Overview",
            load: () => Promise.resolve({}),
            render() {
                return '<div class="card"><h2>Platform Overview</h2><p>Admin analytics and moderation tools load here.</p></div>';
            }
        },
        users: {
            title: "Users",
            load: () => Promise.resolve([]),
            render() {
                return '<div class="card"><h2>User Directory</h2><p>Search, verify tutors, and manage account status.</p></div>';
            }
        },
        posts: {
            title: "Tuition Posts",
            load: () => Promise.resolve([]),
            render() {
                return '<div class="card"><h2>All Tuition Posts</h2></div>';
            }
        },
        audit: {
            title: "Audit Log",
            load: () => Promise.resolve([]),
            render() {
                return '<div class="card"><h2>Audit Trail</h2></div>';
            }
        }
    };
})(window);
