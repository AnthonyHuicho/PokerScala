async function api(ruta, cuerpo) {
    const headers = {'X-Sesion': sessionStorage.getItem('mesa-sesion') || ''};
    const opciones = {headers, cache: 'no-store'};
    if (cuerpo !== undefined) {
        opciones.method = 'POST';
        headers['Content-Type'] = 'application/json';
        opciones.body = JSON.stringify(cuerpo);
    }
    const respuesta = await fetch('/api/' + ruta, opciones);
    const datos = await respuesta.json();
    if (respuesta.status === 401) {
        sessionStorage.removeItem('mesa-sesion');
        sessionStorage.setItem('mesa-aviso', datos.error);
        location.replace('/');
    }
    if (!respuesta.ok) throw new Error(datos.error);
    return datos;
}
