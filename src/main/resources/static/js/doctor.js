import { api } from './api.js';

const doctorId = new URLSearchParams(window.location.search).get('id');
const profile = document.querySelector('[data-doctor-profile]');
const slotsRoot = document.querySelector('[data-doctor-slots]');
const reviewsRoot = document.querySelector('[data-doctor-reviews]');
const documentsPanel = document.querySelector('[data-doctor-documents-panel]');
const documentsRoot = document.querySelector('[data-doctor-documents]');
const documentsCarousel = document.querySelector('[data-documents-carousel]');
const documentsPrev = document.querySelector('[data-documents-prev]');
const documentsNext = document.querySelector('[data-documents-next]');
const pdfList = document.querySelector('[data-doctor-pdf-list]');
const status = document.querySelector('[data-doctor-status]');
const documentViewer = document.querySelector('[data-document-viewer]');
const documentViewerTitle = document.querySelector('[data-document-viewer-title]');
const documentViewerStage = document.querySelector('[data-document-viewer-stage]');
const documentExternalLink = document.querySelector('[data-document-external]');
let doctorDocuments = [];
let carouselSetWidth = 0;
let carouselStep = 0;
let carouselNormalizeTimer = 0;
const bookingDialog = document.querySelector('[data-booking-dialog]');
const bookingTitle = document.querySelector('[data-booking-title]');
const bookingInfo = document.querySelector('[data-booking-info]');
const bookingQuestion = document.querySelector('[data-booking-question]');
const bookingAlert = document.querySelector('[data-booking-alert]');
const bookingConfirmView = document.querySelector('[data-booking-confirm-view]');
const bookingSuccess = document.querySelector('[data-booking-success]');
const bookingSuccessInfo = document.querySelector('[data-booking-success-info]');
const confirmBookingButton = document.querySelector('[data-confirm-booking]');
let currentUser = null;
let currentDoctor = null;
let bookingSlot = null;

if (!doctorId) {
    showError('В адресе страницы нет идентификатора врача.');
} else {
    loadDoctor();
}

bookingDialog?.addEventListener('click', (event) => {
    if (event.target === bookingDialog || event.target.closest('[data-close-booking]')) {
        bookingDialog.close();
    }
});
confirmBookingButton?.addEventListener('click', confirmBooking);

documentsRoot?.addEventListener('click', (event) => {
    const card = event.target.closest('[data-document-index]');
    if (!card) {
        return;
    }
    openDocument(doctorDocuments[Number(card.dataset.documentIndex)]);
});

documentsPrev?.addEventListener('click', () => scrollDocuments(-1));
documentsNext?.addEventListener('click', () => scrollDocuments(1));
documentsRoot?.addEventListener('scroll', () => {
    updateDocumentButtons();
    window.clearTimeout(carouselNormalizeTimer);
    carouselNormalizeTimer = window.setTimeout(normalizeCarousel, 180);
}, { passive: true });
window.addEventListener('resize', () => {
    updateDocumentButtons();
    setupInfiniteCarousel();
});

pdfList?.addEventListener('click', (event) => {
    const item = event.target.closest('[data-document-index]');
    if (!item) {
        return;
    }
    openDocument(doctorDocuments[Number(item.dataset.documentIndex)]);
});

documentViewer?.addEventListener('click', (event) => {
    if (event.target === documentViewer || event.target.closest('[data-close-document]')) {
        documentViewer.close();
    }
});

async function loadDoctor() {
    try {
        const [doctor, slots, user, reviews, documents] = await Promise.all([
            api(`/api/public/doctors/${doctorId}`),
            api(`/api/public/doctors/${doctorId}/slots`),
            getCurrentUser(),
            api(`/api/public/doctors/${doctorId}/reviews`),
            api(`/api/public/doctors/${doctorId}/documents`).catch(() => []),
        ]);
        currentUser = user;
        currentDoctor = doctor;
        document.title = `${doctor.fullName} — МедЗапись`;
        renderProfile(doctor);
        renderDocuments(documents);
        renderSlots(slots);
        renderReviews(reviews);
    } catch (error) {
        console.error(error);
        if (error.status === 404) {
            showError('Врач не найден или больше не принимает.');
        } else {
            showError(error.message || 'Не удалось загрузить карточку врача.');
        }
    }
}

async function getCurrentUser() {
    try {
        return await api('/api/auth/me');
    } catch (error) {
        if (error.status === 401) {
            return null;
        }
        throw error;
    }
}

function renderProfile(doctor) {
    profile.replaceChildren();

    let visual;
    if (doctor.photoUrl) {
        visual = document.createElement('img');
        visual.className = 'profile-photo';
        visual.src = doctor.photoUrl;
        visual.alt = doctor.fullName;
        visual.addEventListener('error', () => {
            visual.replaceWith(profileInitials(doctor.fullName));
        });
    } else {
        visual = profileInitials(doctor.fullName);
    }

    const info = document.createElement('div');
    const eyebrow = document.createElement('p');
    eyebrow.className = 'eyebrow';
    eyebrow.textContent = doctor.specialtyName;
    const name = document.createElement('h1');
    name.textContent = doctor.fullName;
    const bio = document.createElement('p');
    bio.className = 'doctor-profile-bio';
    bio.textContent = doctor.bio || 'Врач пока не добавил описание.';

    const stats = document.createElement('div');
    stats.className = 'profile-stats';
    stats.append(
        stat('Стаж', `${doctor.experienceYears} ${yearsWord(doctor.experienceYears)}`),
        stat('Рейтинг', doctor.reviewCount ? `★ ${doctor.rating.toFixed(1)}` : 'Нет отзывов'),
        stat('Отзывы', String(doctor.reviewCount)),
    );

    info.append(eyebrow, name, bio, stats);
    profile.append(visual, info);
}

function profileInitials(fullName) {
    const avatar = document.createElement('span');
    avatar.className = 'profile-avatar';
    avatar.textContent = initials(fullName);
    return avatar;
}

function renderSlots(slots) {
    slotsRoot.replaceChildren();
    if (!slots.length) {
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.innerHTML = '<strong>Пока нет свободных слотов</strong><p>Загляните позже — врач обновляет расписание.</p>';
        slotsRoot.append(empty);
        return;
    }

    const groups = new Map();
    for (const slot of slots) {
        const date = slot.startsAt.slice(0, 10);
        if (!groups.has(date)) {
            groups.set(date, []);
        }
        groups.get(date).push(slot);
    }

    for (const [date, daySlots] of groups) {
        const group = document.createElement('section');
        group.className = 'slot-day';

        const heading = document.createElement('h3');
        heading.textContent = formatDate(date);

        const list = document.createElement('div');
        list.className = 'slot-list';
        for (const slot of daySlots) {
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'slot-button';
            button.disabled = !slot.available;
            button.title = slot.available ? 'Записаться на это время' : 'Слот недоступен';
            button.textContent = slot.startsAt.slice(11, 16);
            if (slot.available) {
                button.addEventListener('click', () => bookSlot(slot));
            }
            list.append(button);
        }

        group.append(heading, list);
        slotsRoot.append(group);
    }

    const note = document.createElement('p');
    note.className = 'slot-note';
    note.textContent = 'Нажмите на свободное время, чтобы записаться. Для записи нужен аккаунт клиента.';
    slotsRoot.append(note);
}

function renderReviews(reviews) {
    if (!reviewsRoot) {
        return;
    }
    reviewsRoot.replaceChildren();
    if (!reviews.length) {
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.textContent = 'У врача пока нет опубликованных отзывов.';
        reviewsRoot.append(empty);
        return;
    }

    const list = document.createElement('div');
    list.className = 'review-list';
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
        meta.textContent = review.createdAt ? formatDate(review.createdAt.slice(0, 10)) : '';

        card.append(head, comment, meta);
        list.append(card);
    }
    reviewsRoot.append(list);
}

/**
 * Рисует документы врача: изображения — в карусель, PDF — в отдельный список.
 * Карусель дублирует images три раза, чтобы прокрутка была бесконечной.
 */
function renderDocuments(documents) {
    doctorDocuments = Array.isArray(documents) ? documents : [];
    if (!documentsPanel || !documentsRoot) {
        return;
    }
    documentsRoot.replaceChildren();
    pdfList?.replaceChildren();
    if (!doctorDocuments.length) {
        documentsPanel.hidden = true;
        return;
    }
    documentsPanel.hidden = false;

    const images = doctorDocuments
        .map((doctorDocument, index) => ({ doctorDocument, index }))
        .filter((item) => item.doctorDocument.type === 'IMAGE');
    const pdfs = doctorDocuments
        .map((doctorDocument, index) => ({ doctorDocument, index }))
        .filter((item) => item.doctorDocument.type === 'PDF');

    if (documentsCarousel) {
        documentsCarousel.hidden = images.length === 0;
    }
    if (pdfList) {
        pdfList.hidden = pdfs.length === 0;
    }

    // Три копии набора: показываем среднюю, а по краям есть запас для зацикливания.
    const carouselItems = [...images, ...images, ...images];
    for (const { doctorDocument, index } of carouselItems) {
        const card = document.createElement('button');
        card.type = 'button';
        card.className = 'document-card';
        card.dataset.documentIndex = String(index);

        const thumbWrap = document.createElement('span');
        thumbWrap.className = 'document-thumb-wrap';
        const preview = document.createElement('img');
        preview.className = 'document-thumb';
        preview.src = doctorDocument.previewUrl || doctorDocument.url;
        preview.alt = doctorDocument.title;
        preview.loading = 'lazy';
        thumbWrap.append(preview);
        card.append(thumbWrap);

        const body = document.createElement('span');
        body.className = 'document-card-body';
        const title = document.createElement('strong');
        title.textContent = doctorDocument.title;
        const type = document.createElement('span');
        type.textContent = 'Изображение · открыть на весь экран';
        body.append(title, type);
        card.append(body);
        documentsRoot.append(card);
    }
    requestAnimationFrame(() => setupInfiniteCarousel(images.length));

    for (const { doctorDocument, index } of pdfs) {
        const item = document.createElement('button');
        item.type = 'button';
        item.className = 'document-pdf-item';
        item.dataset.documentIndex = String(index);

        const icon = document.createElement('span');
        icon.className = 'document-pdf-icon';
        const fallback = document.createElement('span');
        fallback.className = 'document-pdf-fallback';
        fallback.textContent = 'PDF';
        // Если превью PDF не загрузилось — остаётся аккуратная заглушка с бейджем PDF.
        if (doctorDocument.previewUrl) {
            const iconImage = document.createElement('img');
            iconImage.src = doctorDocument.previewUrl;
            iconImage.alt = '';
            iconImage.loading = 'lazy';
            iconImage.addEventListener('error', () => {
                iconImage.remove();
                icon.classList.add('is-fallback');
            });
            icon.append(iconImage);
        } else {
            icon.classList.add('is-fallback');
        }
        const badge = document.createElement('span');
        badge.className = 'document-pdf-badge';
        badge.textContent = 'PDF';
        icon.append(fallback, badge);

        const info = document.createElement('span');
        info.className = 'document-pdf-info';
        const title = document.createElement('strong');
        title.textContent = doctorDocument.title;
        const hint = document.createElement('span');
        hint.textContent = 'PDF · открыть в просмотрщике';
        info.append(title, hint);

        const open = document.createElement('span');
        open.className = 'document-pdf-open';
        open.textContent = 'Открыть →';

        item.append(icon, info, open);
        pdfList.append(item);
    }

    requestAnimationFrame(updateDocumentButtons);
}

/**
 * Запоминает ширину одного набора и ставит прокрутку в его начало.
 * Дальше normalizeCarousel() незаметно перескакивает между копиями.
 */
function setupInfiniteCarousel(originalCount) {
    if (!documentsRoot || !originalCount) {
        carouselSetWidth = 0;
        carouselStep = 0;
        return;
    }
    const card = documentsRoot.querySelector('.document-card');
    if (!card) {
        return;
    }
    carouselStep = card.getBoundingClientRect().width + 14;
    carouselSetWidth = carouselStep * originalCount;
    documentsRoot.style.scrollBehavior = 'auto';
    documentsRoot.scrollLeft = carouselSetWidth;
    requestAnimationFrame(() => {
        documentsRoot.style.scrollBehavior = '';
        updateDocumentButtons();
    });
}

/**
 * Когда пользователь домотал до второй/третьей копии,
 * возвращаем прокрутку на такую же позицию в средней копии.
 */
function normalizeCarousel() {
    if (!documentsRoot || !carouselSetWidth) {
        return;
    }
    if (documentsRoot.scrollLeft >= carouselSetWidth * 2) {
        documentsRoot.scrollLeft -= carouselSetWidth;
    } else if (documentsRoot.scrollLeft <= 0) {
        documentsRoot.scrollLeft += carouselSetWidth;
    }
    updateDocumentButtons();
}

function scrollDocuments(direction) {
    if (!documentsRoot) {
        return;
    }
    const step = carouselStep || Math.max(280, documentsRoot.clientWidth * 0.8);
    documentsRoot.scrollBy({ left: direction * step, behavior: 'smooth' });
}

function updateDocumentButtons() {
    if (!documentsRoot || !documentsPrev || !documentsNext) {
        return;
    }
    if (carouselSetWidth) {
        documentsPrev.disabled = false;
        documentsNext.disabled = false;
        return;
    }
    const maxScroll = documentsRoot.scrollWidth - documentsRoot.clientWidth;
    documentsPrev.disabled = documentsRoot.scrollLeft <= 2;
    documentsNext.disabled = documentsRoot.scrollLeft >= maxScroll - 2;
}

/** Открывает изображение или PDF в полноэкранном диалоге. */
function openDocument(doctorDocument) {
    if (!doctorDocument || !documentViewer || !documentViewerStage) {
        return;
    }
    documentViewerTitle.textContent = doctorDocument.title;
    documentExternalLink.href = doctorDocument.url;
    documentViewerStage.replaceChildren();

    if (doctorDocument.type === 'IMAGE') {
        const image = document.createElement('img');
        image.className = 'document-full-image';
        image.src = doctorDocument.url;
        image.alt = doctorDocument.title;
        documentViewerStage.append(image);
    } else {
        const frame = document.createElement('iframe');
        frame.className = 'document-full-pdf';
        frame.src = doctorDocument.url;
        frame.title = doctorDocument.title;
        documentViewerStage.append(frame);
    }
    documentViewer.showModal();
}

function bookSlot(slot) {
    if (!currentUser) {
        const next = encodeURIComponent(window.location.pathname + window.location.search);
        window.location.assign(`/login.html?next=${next}`);
        return;
    }
    if (currentUser.role !== 'CLIENT') {
        showStatus('Запись на приём доступна только клиентам.', true);
        return;
    }
    if (!currentDoctor || !bookingDialog) {
        return;
    }

    bookingSlot = slot;
    bookingAlert.hidden = true;
    bookingConfirmView.classList.remove('hidden');
    bookingSuccess.classList.add('hidden');
    if (bookingTitle) {
        bookingTitle.textContent = 'Подтвердите запись';
    }
    bookingInfo.textContent = `${currentDoctor.fullName} · ${currentDoctor.specialtyName}`;
    const date = formatDate(slot.startsAt.slice(0, 10));
    const time = slot.startsAt.slice(11, 16);
    bookingQuestion.textContent = `Вы уверены, что хотите записаться на ${date}, ${time}?`;
    const confirm = confirmBookingButton;
    if (confirm) {
        confirm.disabled = false;
    }
    bookingDialog.showModal();
}

async function confirmBooking() {
    if (!bookingSlot || !currentDoctor) {
        return;
    }
    if (confirmBookingButton) {
        confirmBookingButton.disabled = true;
    }
    bookingAlert.hidden = true;
    try {
        await api('/api/client/appointments', {
            method: 'POST',
            body: JSON.stringify({ slotId: bookingSlot.id }),
        });
        const date = formatDate(bookingSlot.startsAt.slice(0, 10));
        const time = bookingSlot.startsAt.slice(11, 16);
        bookingConfirmView.classList.add('hidden');
        bookingSuccess.classList.remove('hidden');
        if (bookingTitle) {
            bookingTitle.textContent = 'Запись создана';
        }
        bookingInfo.textContent = `${currentDoctor.fullName} · ${currentDoctor.specialtyName}`;
        bookingSuccessInfo.textContent = `${currentDoctor.fullName}, ${date} в ${time}. Запись сохранена в личном кабинете.`;
        await loadDoctor();
    } catch (error) {
        bookingAlert.textContent = error.message || 'Не удалось создать запись.';
        bookingAlert.hidden = false;
        if (confirmBookingButton) {
            confirmBookingButton.disabled = false;
        }
    }
}

function showStatus(message, isError) {
    if (!status) {
        return;
    }
    status.textContent = message;
    status.classList.remove('hidden');
    status.classList.toggle('is-error', Boolean(isError));
    status.className = isError ? 'catalog-status is-error' : 'catalog-status';
}

function showError(message) {
    profile.replaceChildren();
    const error = document.createElement('div');
    error.className = 'empty-state is-error';
    error.textContent = message;
    profile.append(error);
    slotsRoot.replaceChildren();
    if (status) {
        status.textContent = '';
    }
}

function stat(label, value) {
    const element = document.createElement('div');
    const labelElement = document.createElement('span');
    labelElement.textContent = label;
    const valueElement = document.createElement('strong');
    valueElement.textContent = value;
    element.append(valueElement, labelElement);
    return element;
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        weekday: 'long',
        day: 'numeric',
        month: 'long',
    }).format(value);
}

function initials(fullName) {
    return fullName
        .split(/\s+/)
        .filter(Boolean)
        .slice(0, 2)
        .map((part) => part[0].toUpperCase())
        .join('');
}

function yearsWord(years) {
    if (years % 10 === 1 && years % 100 !== 11) {
        return 'год';
    }
    if ([2, 3, 4].includes(years % 10) && ![12, 13, 14].includes(years % 100)) {
        return 'года';
    }
    return 'лет';
}
