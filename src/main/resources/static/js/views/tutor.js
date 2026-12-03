(function (global) {
    "use strict";

    global.Views = global.Views || {};
    global.Views.TUTOR = {
        recommended: {
            title: "Recommended Tuition",
            load: () => global.Api.posts.recommended(),
            render(posts) {
                if (!posts || posts.length === 0) {
                    return '<div class="empty-state"><h2>No matching posts yet</h2><p>Complete your tutor profile to see personalized tuition matches.</p></div>';
                }
                return '<div class="card"><p>Found ' + posts.length + " matching tuition post(s).</p></div>";
            }
        },
        applications: {
            title: "My Applications",
            load: () => global.Api.applications.mine(),
            render(apps) {
                if (!apps || apps.length === 0) {
                    return '<div class="empty-state"><h2>No applications yet</h2><p>Apply to recommended tuition posts to track your progress here.</p></div>';
                }
                return '<div class="card"><p>You have ' + apps.length + " application(s).</p></div>";
            }
        },
        demos: {
            title: "Demo Sessions",
            load: () => Promise.resolve([]),
            render() {
                return '<div class="empty-state"><h2>No demo sessions scheduled</h2><p>Guardians schedule trial sessions after shortlisting your application.</p></div>';
            }
        },
        profile: {
            title: "My Profile",
            load: () => global.Api.profile.getTutor(),
            render(profile) {
                return (
                    '<div class="card"><h2>Tutor Profile</h2><p>Completeness: ' +
                    global.App.escapeHtml(profile.completeness) +
                    "%</p></div>"
                );
            }
        }
    };
})(window);
