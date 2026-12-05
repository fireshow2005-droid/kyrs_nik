import { api } from './api.js';

const root = document.querySelector('[data-client-appointments]');
const alertBox = document.querySelector('[data-client-alert]');
const dialog = document.querySelector('[data-reschedule-dialog]');
const dialogSlots = document.querySelector('[data-reschedule-slots]');
const dialogInfo = document.querySelector('[data-reschedule-info]');
const dialogAlert = document.querySelector('[data-reschedule-alert]');
const reviewDialog = document.querySelector('[data-review-dialog]');
const reviewForm = document.querySelector('[data-review-form]');
const reviewTitle = document.querySelector('[data-review-title]');
const reviewInfo = document.querySelector('[data-review-info]');
const reviewAlert = document.querySelector('[data-review-alert]');
let rescheduling = null;
let reviewTarget = null;
let currentAppointments = [];
let currentReviews = new Map();

if (root) {
    if (new URLSearchParams(window.location.search).get('booked') === '1') {
        showAlert('Запись создана. Она появилась в списке предстоящих приёмов.', false);
        window.history.replaceState(null, '', window.location.pathname);
    }

    loadAppointments();

    root.addEventListener('click', async (event) => {
        const cancelButton = event.target.closest('[data-cancel-appointment]');
        if (cancelButton) {
            await cancelAppointment(Number(cancelButton.dataset.cancelAppointment));
            return;
        }
        const rescheduleButton = event.target.closest('[data-reschedule-appointment]');
        if (rescheduleButton) {
            await openReschedule(Number(rescheduleButton.dataset.rescheduleAppointment));
            return;
        }
        const reviewButton = event.target.closest('[data-review-appointment]');
        if (reviewButton) {
            openReview(Number(reviewButton.dataset.reviewAppointment));
        }
    });

    dialog?.addEventListener('click', (event) => {
        if (event.target === dialog || event.target.closest('[data-close-dialog]')) {
            dialog.close();
        }
    });

    reviewDialog?.addEventListener('click', (event) => {
        if (event.target === reviewDialog || event.target.closest('[data-close-review-dialog]')) {
            reviewDialog.close();
        }
    });

    dialogSlots?.addEventListener('click', async (event) => {
        const button = event.target.closest('[data-new-slot]');
        if (!button || !rescheduling) {
            return;
        }
        button.disabled = true;
        try {
            await api(`/api/client/appointments/${rescheduling.id}/reschedule`, {
                method: 'POST',
                body: JSON.stringify({ newSlotId: Number(button.dataset.newSlot) }),
            });
            dialog.close();
            showAlert('Приём перенесён на выбранное время.', false);
            await loadAppointments();
        } catch (error) {
            showDialogError(error.message || 'Не удалось перенести запись.');
            button.disabled = false;
        }
    });

    reviewForm?.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!reviewTarget) {
            return;
        }
        reviewAlert.hidden = true;
        const submit = reviewForm.querySelector('[type="submit"]');
        submit.disabled = true;
        try {
            const body = JSON.stringify({
                rating: Number(reviewForm.elements.rating.value),
                comment: reviewForm.elements.comment.value,
            });
            if (reviewTarget.review) {
                await api(`/api/client/reviews/${reviewTarget.review.id}`, {
                    method: 'PUT',
                    body,
                });
            } else {
                await api(`/api/client/appointments/${reviewTarget.appointment.id}/review`, {
                    method: 'POST',
                    body,
                });
            }
            reviewDialog.close();
            showAlert('Отзыв отправлен на модерацию.', false);
            await loadAppointments();
        } catch (error) {
            reviewAlert.textContent = error.message || 'Не удалось отправить отзыв.';
            reviewAlert.hidden = false;
            reviewAlert.classList.remove('is-success');
        } finally {
            submit.disabled = false;
        }
    });
}

async function loadAppointments() {
    root.replaceChildren(createMessage('Загружаем приёмы…'));
    try {
        const [appointments, reviews] = await Promise.all([
            api('/api/client/appointments'),
            api('/api/client/reviews'),
        ]);
        currentAppointments = appointments;
        currentReviews = new Map(reviews.map((review) => [review.appointmentId, review]));
        renderAppointments(appointments, currentReviews);
    } catch (error) {
        root.replaceChildren(createMessage(error.message || 'Не удалось загрузить приёмы.', true));
    }
}

function renderAppointments(appointments, reviews) {
    root.replaceChildren();
    const upcoming = appointments
        .filter((appointment) => appointment.status === 'BOOKED')
        .sort(byStart);
    const history = appointments
        .filter((appointment) => appointment.status !== 'BOOKED')
        .sort(byStart)
        .reverse();

    root.append(section('Предстоящие приёмы', upcoming, false, reviews));
    root.append(section('История', history, true, reviews));
}

function section(title, appointments, history, reviews) {
    const wrapper = document.createElement('section');
    wrapper.className = 'appointment-section';
    const heading = document.createElement('h3');
    heading.textContent = title;
    wrapper.append(heading);

    if (!appointments.length) {
        wrapper.append(createMessage(history ? 'Завершённых и отменённых приёмов пока нет.' : 'У вас пока нет предстоящих приёмов.'));
        return wrapper;
    }

    const list = document.createElement('div');
    list.className = 'appointment-list';
    for (const appointment of appointments) {
        list.append(createAppointmentCard(appointment, reviews.get(appointment.id)));
    }
    wrapper.append(list);
    return wrapper;
}

function createAppointmentCard(appointment, review) {
    const card = document.createElement('article');
    card.className = 'appointment-card';

    const main = document.createElement('div');
    main.className = 'appointment-main';

    const time = document.createElement('div');
    time.className = 'appointment-time';
    const date = document.createElement('strong');
    date.textContent = formatDate(appointment.startsAt.slice(0, 10));
    const hours = document.createElement('span');
    hours.textContent = `${appointment.startsAt.slice(11, 16)}–${appointment.endsAt.slice(11, 16)}`;
    time.append(date, hours);

    const info = document.createElement('div');
    const doctor = document.createElement('h3');
    doctor.textContent = appointment.doctorName;
    const specialty = document.createElement('p');
    specialty.textContent = appointment.specialtyName;
    info.append(doctor, specialty);

    main.append(time, info);

    const status = document.createElement('span');
    status.className = `status-badge status-${appointment.status.toLowerCase()}`;
    status.textContent = appointment.statusTitle;

    const actions = document.createElement('div');
    actions.className = 'appointment-actions';
    if (appointment.status === 'BOOKED') {
        if (appointment.canReschedule) {
            const reschedule = document.createElement('button');
            reschedule.type = 'button';
            reschedule.className = 'btn btn-ghost btn-small';
            reschedule.textContent = 'Перенести';
            reschedule.dataset.rescheduleAppointment = appointment.id;
            actions.append(reschedule);
        }
        if (appointment.canCancel) {
            const cancel = document.createElement('button');
            cancel.type = 'button';
            cancel.className = 'btn btn-ghost btn-small';
            cancel.textContent = 'Отменить';
            cancel.dataset.cancelAppointment = appointment.id;
            actions.append(cancel);
        }
        if (!appointment.canCancel) {
            const note = document.createElement('span');
            note.className = 'appointment-note';
            note.textContent = 'Отмена менее чем за 2 часа недоступна';
            actions.append(note);
        }
    } else if (appointment.status === 'COMPLETED') {
        if (!review) {
            const leaveReview = document.createElement('button');
            leaveReview.type = 'button';
            leaveReview.className = 'btn btn-primary btn-small';
            leaveReview.textContent = 'Оставить отзыв';
            leaveReview.dataset.reviewAppointment = appointment.id;
            actions.append(leaveReview);
        } else if (review.status === 'REJECTED') {
            const badge = document.createElement('span');
            badge.className = 'review-status-badge is-rejected';
            badge.textContent = 'Отзыв отклонён';
            const edit = document.createElement('button');
            edit.type = 'button';
            edit.className = 'btn btn-ghost btn-small';
            edit.textContent = 'Исправить отзыв';
            edit.dataset.reviewAppointment = appointment.id;
            actions.append(badge, edit);
        } else if (review.status === 'APPROVED') {
            const badge = document.createElement('span');
            badge.className = 'review-status-badge is-approved';
            badge.textContent = `Отзыв опубликован · ${'★'.repeat(review.rating)}`;
            actions.append(badge);
        } else {
            const badge = document.createElement('span');
            badge.className = 'review-status-badge is-pending';
            badge.textContent = 'Отзыв на модерации';
            actions.append(badge);
        }
    } else if (appointment.cancelReason) {
        const note = document.createElement('span');
        note.className = 'appointment-note';
        note.textContent = `Причина: ${appointment.cancelReason}`;
        actions.append(note);
    }

    card.append(main, status, actions);
    return card;
}

function openReview(appointmentId) {
    const appointment = currentAppointments.find((item) => item.id === appointmentId);
    if (!appointment) {
        return;
    }
    const review = currentReviews.get(appointmentId) ?? null;
    reviewTarget = { appointment, review };
    reviewTitle.textContent = review ? 'Исправить отзыв' : 'Оставить отзыв';
    reviewInfo.textContent = `${appointment.doctorName}, ${formatDate(appointment.startsAt.slice(0, 10))}`;
    reviewForm.elements.rating.value = String(review?.rating ?? 5);
    reviewForm.elements.comment.value = review?.comment ?? '';
    reviewAlert.hidden = true;
    reviewDialog.showModal();
}

async function cancelAppointment(id) {
    const reason = window.prompt('Причина отмены (необязательно):', '');
    if (reason === null) {
        return;
    }
    try {
        await api(`/api/client/appointments/${id}/cancel`, {
            method: 'POST',
            body: JSON.stringify({ reason }),
        });
        showAlert('Запись отменена.', false);
        await loadAppointments();
    } catch (error) {
        showAlert(error.message || 'Не удалось отменить запись.', true);
    }
}

async function openReschedule(id) {
    const button = document.querySelector(`[data-reschedule-appointment="${id}"]`);
    if (!button) {
        return;
    }
    const card = button.closest('.appointment-card');
    const title = card.querySelector('h3')?.textContent ?? '';
    const time = card.querySelector('.appointment-time span')?.textContent ?? '';

    try {
        const appointments = await api('/api/client/appointments');
        rescheduling = appointments.find((appointment) => appointment.id === id) ?? null;
        if (!rescheduling) {
            return;
        }
        dialogInfo.textContent = `${title}, ${time}. Выберите новый свободный слот.`;
        dialogAlert.hidden = true;
        dialogSlots.replaceChildren(createMessage('Загружаем свободные слоты…'));
        dialog.showModal();

        const slots = await api(`/api/public/doctors/${rescheduling.doctorId}/slots`);
        dialogSlots.replaceChildren();
        if (!slots.length) {
            dialogSlots.append(createMessage('У этого врача пока нет других свободных слотов.'));
            return;
        }
        for (const slot of slots) {
            const slotButton = document.createElement('button');
            slotButton.type = 'button';
            slotButton.className = 'slot-button';
            slotButton.dataset.newSlot = slot.id;
            slotButton.textContent = `${formatDate(slot.startsAt.slice(0, 10))}, ${slot.startsAt.slice(11, 16)}`;
            dialogSlots.append(slotButton);
        }
    } catch (error) {
        if (dialog.open) {
            showDialogError(error.message || 'Не удалось загрузить слоты.');
        } else {
            showAlert(error.message || 'Не удалось открыть перенос.', true);
        }
    }
}

function showAlert(message, isError) {
    alertBox.textContent = message;
    alertBox.hidden = false;
    alertBox.classList.toggle('is-success', !isError);
}

function showDialogError(message) {
    dialogAlert.textContent = message;
    dialogAlert.hidden = false;
    dialogAlert.classList.remove('is-success');
}

function createMessage(text, isError = false) {
    const element = document.createElement('p');
    element.className = `empty-state${isError ? ' is-error' : ''}`;
    element.textContent = text;
    return element;
}

function byStart(a, b) {
    return a.startsAt.localeCompare(b.startsAt);
}

function formatDate(date) {
    const value = new Date(`${date}T00:00:00`);
    return new Intl.DateTimeFormat('ru-RU', {
        day: 'numeric',
        month: 'long',
        weekday: 'short',
    }).format(value);
}
