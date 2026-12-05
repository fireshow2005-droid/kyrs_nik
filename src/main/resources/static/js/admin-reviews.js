import { api } from './api.js';

const reviewsRoot = document.querySelector('[data-admin-reviews]');
const alertBox = document.querySelector('[data-admin-reviews-alert]');

if (reviewsRoot) {
    loadReviews();
    reviewsRoot.addEventListener('click', async (event) => {
        const approve = event.target.closest('[data-approve-review]');
        if (approve) {
            await moderate(Number(approve.dataset.approveReview), 'approve');
            return;
        }
        const reject = event.target.closest('[data-reject-review]');
        if (reject) {
            await moderate(Number(reject.dataset.rejectReview), 'reject');
        }
    });
}

async function loadReviews() {
    reviewsRoot.replaceChildren(createMessage('Загружаем отзывы…'));
    try {
        const reviews = await api('/api/admin/reviews?status=PENDING');
        renderReviews(reviews);
    } catch (error) {
        reviewsRoot.replaceChildren(createMessage(error.message || 'Не удалось загрузить отзывы.', true));
    }
}

function renderReviews(reviews) {
    reviewsRoot.replaceChildren();
    if (!reviews.length) {
        reviewsRoot.append(createMessage('Отзывов, ожидающих модерации, нет.'));
        return;
    }
    for (const review of reviews) {
        const card = document.createElement('article');
        card.className = 'moderation-card';

        const head = document.createElement('div');
        head.className = 'moderation-head';
        const author = document.createElement('div');
        const name = document.createElement('strong');
        name.textContent = review.clientName;
        const doctor = document.createElement('span');
        doctor.textContent = `Врач: ${review.doctorName} · ${formatDate(review.startsAt.slice(0, 10))}`;
        author.append(name, doctor);
        const stars = document.createElement('span');
        stars.className = 'review-stars';
        stars.textContent = '★'.repeat(review.rating) + '☆'.repeat(5 - review.rating);
        head.append(author, stars);

        const comment = document.createElement('p');
        comment.className = 'review-comment';
        comment.textContent = review.comment || 'Без комментария';

        const actions = document.createElement('div');
        actions.className = 'moderation-actions';
        const approve = document.createElement('button');
        approve.type = 'button';
        approve.className = 'btn btn-primary btn-small';
        approve.textContent = 'Одобрить';
        approve.dataset.approveReview = review.id;
        const reject = document.createElement('button');
        reject.type = 'button';
        reject.className = 'btn btn-ghost btn-small';
        reject.textContent = 'Отклонить';
        reject.dataset.rejectReview = review.id;
        actions.append(approve, reject);

        card.append(head, comment, actions);
        reviewsRoot.append(card);
    }
}

async function moderate(id, action) {
    const button = document.querySelector(
        action === 'approve' ? `[data-approve-review="${id}"]` : `[data-reject-review="${id}"]`,
    );
    if (button) {
        button.disabled = true;
    }
    try {
        await api(`/api/admin/reviews/${id}/${action}`, { method: 'POST' });
        showAlert(action === 'approve' ? 'Отзыв одобрен и опубликован.' : 'Отзыв отклонён.', false);
        await loadReviews();
    } catch (error) {
        showAlert(error.message || 'Не удалось изменить статус отзыва.', true);
        if (button) {
            button.disabled = false;
        }
    }
}

function showAlert(message, isError) {
    alertBox.textContent = message;
    alertBox.hidden = false;
    alertBox.classList.toggle('is-success', !isError);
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
    }).format(value);
}
