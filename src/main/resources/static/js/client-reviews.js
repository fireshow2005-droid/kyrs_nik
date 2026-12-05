import { api } from './api.js';

const root = document.querySelector('[data-client-reviews]');
const alertBox = document.querySelector('[data-client-reviews-alert]');

if (root) {
    loadReviews();
}

async function loadReviews() {
    root.replaceChildren(createMessage('Загружаем отзывы…'));
    try {
        const reviews = await api('/api/client/reviews');
        renderReviews(reviews);
    } catch (error) {
        root.replaceChildren(createMessage(error.message || 'Не удалось загрузить отзывы.', true));
    }
}

function renderReviews(reviews) {
    root.replaceChildren();
    if (!reviews.length) {
        root.append(createMessage('Отзывов пока нет. Оставить отзыв можно после завершённого приёма.'));
        return;
    }

    for (const review of reviews) {
        const card = document.createElement('article');
        card.className = 'review-card';

        const head = document.createElement('div');
        head.className = 'review-head';
        const author = document.createElement('strong');
        author.textContent = review.doctorName;
        const stars = document.createElement('span');
        stars.className = 'review-stars';
        stars.textContent = '★'.repeat(review.rating) + '☆'.repeat(5 - review.rating);
        head.append(author, stars);

        const status = document.createElement('span');
        status.className = `review-status-badge is-${review.status.toLowerCase()}`;
        status.textContent = review.statusTitle;

        const comment = document.createElement('p');
        comment.className = 'review-comment';
        comment.textContent = review.comment || 'Без комментария';

        const meta = document.createElement('span');
        meta.className = 'review-meta';
        meta.textContent = `${review.specialtyName} · ${formatDate(review.startsAt.slice(0, 10))}`;

        card.append(head, status, comment, meta);
        if (review.canEdit) {
            const edit = document.createElement('a');
            edit.className = 'btn btn-ghost btn-small';
            edit.href = '/client-appointments.html';
            edit.textContent = 'Исправить отзыв';
            card.append(edit);
        }
        root.append(card);
    }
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
