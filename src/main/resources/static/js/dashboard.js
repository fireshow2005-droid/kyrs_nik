import { getMe, logout, ROLE_HOME } from './api.js';

const expectedRole = document.body.dataset.role;
const logoutButton = document.querySelector('[data-logout]');

if (logoutButton) {
    logoutButton.addEventListener('click', async () => {
        logoutButton.disabled = true;
        try {
            await logout();
        } finally {
            window.location.assign('/login.html');
        }
    });
}

try {
    const user = await getMe();

    if (expectedRole && user.role !== expectedRole) {
        window.location.assign(ROLE_HOME[user.role] ?? '/');
    } else {
        setText('[data-user-name]', user.fullName);
        setText('[data-user-fullname]', user.fullName);
        setText('[data-user-email]', user.email);
        setText('[data-user-phone]', user.phone);
        document.querySelectorAll('[data-user-role]').forEach((element) => {
            element.textContent = user.roleTitle;
        });
        document.querySelectorAll('[data-public-link]').forEach((link) => {
            link.href = `/doctor.html?id=${user.id}`;
        });
    }
} catch (error) {
    if (error.status === 401) {
        window.location.assign('/login.html');
    } else {
        console.error(error);
        setText('[data-user-name]', 'Ошибка загрузки');
    }
}

function setText(selector, value) {
    document.querySelectorAll(selector).forEach((element) => {
        element.textContent = value;
    });
}
