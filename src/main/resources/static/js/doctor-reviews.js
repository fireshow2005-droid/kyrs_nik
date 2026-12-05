import { api } from './api.js';

const statsRoot = document.querySelector('[data-doctor-stats]');
const reviewsRoot = document.querySelector('[data-doctor-reviews]');

if (statsRoot && reviewsRoot) {
    load();
}

async function load() {
    statsRoot.replaceChildren(createMessage('Загружаем статистику…'));
    reviewsRoot.replaceChildren(createMessage('Загружаем отзывы…'));
    try {
        const [stats, reviews] = await Promise.all([
            api('/api/doctor/statistics'),
            api('/api/doctor/reviews'),
        ]);
        renderStats(stats);
        renderReviews(reviews);
    } catch (error) {
        statsRoot.replaceChildren(createMessage(error.message || 'Не удалось загрузить статистику.', true));
        reviewsRoot.replaceChildren(createMessage(error.message || 'Не удалось загрузить отзывы.', true));
    }
}

function renderStats(stats) {
    statsRoot.replaceChildren(
        statCard(stats.appointments, 'Всего приёмов'),
        statCard(stats.completed, 'Завершено'),
        statCard(stats.booked, 'Активные'),
        statCard(stats.cancelled, 'Отменённые'),
        statCard(stats.approvedReviews, 'Отзывы'),
        statCard(stats.averageRating ? `★ ${stats.averageRating.toFixed(1)}` : '—', 'Рейтинг'),
    );
}

function renderReviews(reviews) {
    reviewsRoot.replaceChildren();
    if (!reviews.length) {
        reviewsRoot.append(createMessage('Опубликованных отзывов пока нет.'));
        return;
    }
    for (const review of reviews) {
        const card = document.createElement('article');
        card.className = 'review-card';

        const head = document.createElement('div');
        head.className = 'review-head';
        const author = document.createElement('strong');
        author.textContent = review.clientName;
        const stars = document.createElement('span');
        stars.className = 'review-stars';
        stars.textContent = '★'.repeat(review.rating) + '☆'.repeat(5 - review.rating);
        head.append(author, stars);

        const comment = document.createElement('p');
        comment.className = 'review-comment';
        comment.textContent = review.comment || 'Без комментария';

        const meta = document.createElement('span');
        meta.className = 'review-meta';
        meta.textContent = formatDate(review.createdAt.slice(0, 10));

        card.append(head, comment, meta);
        reviewsRoot.append(card);
    }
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

function createMessage(text, isError = false) {
    const element = document.createElement('p');
    element.className = `empty-state${isError ? ' is-error' : ''}`;
    element.textContent = text;
    return element;
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
        year: 'numeric',
    }).format(value);
}
