// Куда отправлять пользователя после входа — в зависимости от роли.
export const ROLE_HOME = {
    CLIENT: '/client.html',
    DOCTOR: '/doctor-dashboard.html',
    ADMIN: '/admin.html',
};

// Единая ошибка API: status + code + сообщение + ошибки конкретных полей.
export class ApiError extends Error {
    constructor(status, code, message, fieldErrors = {}) {
        super(message);
        this.name = 'ApiError';
        this.status = status;
        this.code = code;
        this.fieldErrors = fieldErrors;
    }
}

/**
 * Обёртка над fetch для всех страниц.
 * credentials: same-origin — браузер сам прикладывает cookie SESSION.
 */
export async function api(path, options = {}) {
    const { method = 'GET', body, headers = {}, ...rest } = options;
    const requestHeaders = { Accept: 'application/json', ...headers };
    if (body !== undefined) {
        requestHeaders['Content-Type'] = 'application/json';
    }

    let response;
    try {
        response = await fetch(path, {
            method,
            body,
            headers: requestHeaders,
            credentials: 'same-origin',
            ...rest,
        });
    } catch (error) {
        throw new ApiError(0, 'NETWORK_ERROR', 'Не удалось связаться с сервером');
    }

    if (response.status === 204) {
        return null;
    }

    const text = await response.text();
    let payload = null;
    if (text) {
        try {
            payload = JSON.parse(text);
        } catch {
            payload = null;
        }
    }

    if (!response.ok) {
        throw new ApiError(
            response.status,
            payload?.code ?? 'ERROR',
            payload?.message ?? 'Не удалось выполнить запрос',
            payload?.fieldErrors ?? {},
        );
    }

    return payload;
}

/** Текущий пользователь или 401, если гость. */
export function getMe() {
    return api('/api/auth/me');
}

export async function logout() {
    try {
        await api('/api/auth/logout', { method: 'POST' });
    } catch (error) {
        if (error.status !== 401) {
            throw error;
        }
    }
}
