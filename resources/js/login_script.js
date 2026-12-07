const entrar = document.getElementById('btn-entrar');
const nombre = document.getElementById('nombre-input');
const error = document.getElementById('login-error');
error.textContent = sessionStorage.getItem('mesa-aviso') || '';
sessionStorage.removeItem('mesa-aviso');
if (sessionStorage.getItem('mesa-sesion')) location.replace('/mesa');
entrar.onclick = async () => {
    if (!nombre.value.trim()) { error.textContent = 'Escribe tu nombre.'; return; }
    entrar.disabled = true;
    try {
        const datos = await api('conectar', {nombre: nombre.value.trim()});
        sessionStorage.setItem('mesa-sesion', datos.sesion);
        location.assign('/mesa');
    } catch (e) {
        error.textContent = e.message;
        entrar.disabled = false;
    }
};
nombre.onkeydown = e => { if (e.key === 'Enter') entrar.click(); };
