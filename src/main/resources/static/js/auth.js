import { api, ApiError, ROLE_HOME } from './api.js';

const form = document.querySelector('[data-auth-form]');
if (form) {
    const mode = form.dataset.mode;
    const alertBox = form.querySelector('[data-form-alert]');
    const submitButton = form.querySelector('[data-submit]');
    const submitLabel = submitButton.textContent;

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        clearErrors();

        const data = Object.fromEntries(new FormData(form).entries());

        if (mode === 'register' && data.password !== data.passwordConfirm) {
            showFieldError('passwordConfirm', 'Пароли не совпадают');
            return;
        }

        const payload = mode === 'register'
            ? {
                fullName: data.fullName,
                email: data.email,
                phone: data.phone,
                password: data.password,
            }
            : {
                email: data.email,
                password: data.password,
            };

        submitButton.disabled = true;
        submitButton.textContent = 'Подождите…';

        try {
            const endpoint = mode === 'register' ? '/api/auth/register' : '/api/auth/login';
            const user = await api(endpoint, {
                method: 'POST',
                body: JSON.stringify(payload),
            });
            const next = new URLSearchParams(window.location.search).get('next');
            if (next && next.startsWith('/') && !next.startsWith('//')) {
                window.location.assign(next);
            } else {
                window.location.assign(ROLE_HOME[user.role] ?? '/');
            }
        } catch (error) {
            if (error instanceof ApiError) {
                if (Object.keys(error.fieldErrors).length > 0) {
                    for (const [field, message] of Object.entries(error.fieldErrors)) {
                        showFieldError(field, message);
                    }
                } else {
                    showAlert(error.message);
                }
            } else {
                showAlert('Не удалось выполнить запрос');
            }
        } finally {
            submitButton.disabled = false;
            submitButton.textContent = submitLabel;
        }
    });

    document.querySelectorAll('[data-demo-email]').forEach((button) => {
        button.addEventListener('click', () => {
            form.elements.email.value = button.dataset.demoEmail;
            form.elements.password.value = button.dataset.demoPassword;
            form.elements.password.focus();
        });
    });

    function clearErrors() {
        alertBox.hidden = true;
        alertBox.textContent = '';
        form.querySelectorAll('[data-error-for]').forEach((element) => {
            element.textContent = '';
        });
        form.querySelectorAll('input').forEach((input) => {
            input.removeAttribute('aria-invalid');
        });
    }

    function showAlert(message) {
        alertBox.textContent = message;
        alertBox.hidden = false;
    }

    function showFieldError(field, message) {
        const errorElement = form.querySelector(`[data-error-for="${field}"]`);
        if (errorElement) {
            errorElement.textContent = message;
        }
        const input = form.elements[field];
        if (input) {
            input.setAttribute('aria-invalid', 'true');
        }
    }
}
