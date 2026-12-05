import { api, ROLE_HOME } from './api.js';

const nav = document.querySelector('[data-public-auth]');

// Шапка публичных страниц: если сессия есть, показываем ссылку в кабинет.
if (nav) {
    try {
        const user = await api('/api/auth/me');
        document.querySelectorAll('[data-auth-login], [data-auth-register]').forEach((element) => {
            element.classList.add('hidden');
        });
        const cabinetLabel = user.role === 'ADMIN'
            ? 'Панель администратора'
            : user.role === 'DOCTOR'
                ? 'Кабинет врача'
                : 'Личный кабинет';
        document.querySelectorAll('[data-auth-cabinet]').forEach((cabinet) => {
            cabinet.href = ROLE_HOME[user.role] ?? '/';
            cabinet.textContent = cabinetLabel;
            cabinet.classList.remove('hidden');
        });
        const heroLink = document.querySelector('[data-auth-hero]');
        if (heroLink) {
            heroLink.href = ROLE_HOME[user.role] ?? '/';
            heroLink.textContent = 'Перейти в кабинет';
        }
    } catch (error) {
        if (error.status !== 401) {
            console.error(error);
        }
    }
}
