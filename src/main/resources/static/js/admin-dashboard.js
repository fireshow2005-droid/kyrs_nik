import { api } from './api.js';

const statsRoot = document.querySelector('[data-admin-stats]');
const attentionRoot = document.querySelector('[data-admin-attention]');
const alertBox = document.querySelector('[data-admin-overview-alert]');

if (statsRoot && attentionRoot) {
    loadOverview();
}

async function loadOverview() {
    try {
        const stats = await api('/api/admin/statistics');
        renderStats(stats);
        renderAttention(stats);
    } catch (error) {
        showAlert(error.message || 'Не удалось загрузить статистику.', true);
    }
}

function renderStats(stats) {
    statsRoot.replaceChildren(
        statCard(stats.users, 'Пользователи'),
        statCard(stats.doctors, 'Врачи'),
        statCard(stats.clients, 'Клиенты'),
        statCard(stats.appointments, 'Всего приёмов'),
        statCard(stats.completed, 'Завершено'),
        statCard(stats.pendingReviews, 'На модерации'),
        statCard(stats.averageRating ? `★ ${stats.averageRating.toFixed(1)}` : '—', 'Средний рейтинг'),
    );
}

function renderAttention(stats) {
    attentionRoot.replaceChildren();
    const title = document.createElement('h3');
    const description = document.createElement('p');
    const link = document.createElement('a');
    link.className = 'btn btn-primary';

    if (stats.pendingReviews > 0) {
        title.textContent = `${stats.pendingReviews} ${reviewsWord(stats.pendingReviews)} ждут проверки`;
        description.textContent = 'Одобрите или отклоните отзывы, чтобы они появились в карточках врачей.';
        link.href = '/admin-reviews.html';
        link.textContent = 'Перейти к модерации';
    } else {
        title.textContent = 'Очередь модерации пуста';
        description.textContent = 'Новые отзывы появятся здесь после отправки клиентами.';
        link.href = '/admin-doctors.html';
        link.textContent = 'Управление врачами';
    }
    attentionRoot.append(title, description, link);
}

function statCard(value, label) {
    const card = document.createElement('div');
    card.className = 'stat-card';
    const valueElement = document.createElement('strong');
    valueElement.className = 'stat-value';
    valueElement.textContent = value;
    const labelElement = document.createElement('span');
    labelElement.className = 'stat-label';
    labelElement.textContent = label;
    card.append(valueElement, labelElement);
    return card;
}

function showAlert(message, isError) {
    if (!alertBox) {
        return;
    }
    alertBox.textContent = message;
    alertBox.hidden = false;
    alertBox.classList.toggle('is-success', !isError);
}

function reviewsWord(count) {
    if (count % 10 === 1 && count % 100 !== 11) {
        return 'отзыв';
    }
    if ([2, 3, 4].includes(count % 10) && ![12, 13, 14].includes(count % 100)) {
        return 'отзыва';
    }
    return 'отзывов';
}
