(function (global) {
    "use strict";

    global.Views = global.Views || {};
    global.Views.GUARDIAN = {
        dashboard: {
            title: "Guardian Dashboard",
            load: () => global.Api.posts.mine(),
            render(posts) {
                const count = Array.isArray(posts) ? posts.length : 0;
                return (
                    '<div class="stats-grid">' +
                    '<div class="card"><div class="stat-label">My Tuition Posts</div><div class="stat-value" id="g-post-count">' +
                    count +
                    "</div></div>" +
                    "</div>" +
                    '<div class="card"><h2>Welcome</h2><p>Manage your tuition posts and review tutor applications from the sidebar.</p></div>'
                );
            },
            afterRender(root, posts) {
                const count = Array.isArray(posts) ? posts.length : 0;
                global.App.motion.countUp(root.querySelector("#g-post-count"), count);
            }
        },
        posts: {
            title: "My Posts",
            load: () => global.Api.posts.mine(),
            render(posts) {
                if (!posts || posts.length === 0) {
                    return '<div class="empty-state"><h2>No tuition posts yet</h2><p>Create your first tuition post to find matching tutors in Khulna.</p></div>';
                }
                return '<div class="card"><p>Loaded ' + posts.length + " post(s).</p></div>";
            }
        },
        post: {
            title: "Post Details",
            load: (params) => global.Api.posts.get(params.id),
            render(post) {
                return '<div class="card"><h2>' + global.App.escapeHtml(post.title) + "</h2></div>";
            }
        },
        demos: {
            title: "Demo Sessions",
            load: () => Promise.resolve([]),
            render() {
                return '<div class="empty-state"><h2>No demo sessions scheduled</h2><p>Shortlist an applicant to schedule a trial session.</p></div>';
            }
        },
        settings: {
            title: "Settings",
            load: () => global.Api.profile.getGuardian(),
            render(profile) {
                return (
                    '<div class="card"><h2>Account Settings</h2><p>Signed in as ' +
                    global.App.escapeHtml(profile.name) +
                    " (" +
                    global.App.escapeHtml(profile.email) +
                    ")</p></div>"
                );
            }
        }
    };
})(window);
