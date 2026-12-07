const SUIT_ROW = { 'h':0, 'd':1, 's':2, 'c':3 }; // hearts, diamonds, spades y clubs
const RANK_COL = { 'A':0,'2':1,'3':2,'4':3,'5':4,'6':5,'7':6, '8':7,'9':8,'10':9,'J':10,'Q':11,'K':12 };
let ultimo;
let enviando = false;
const el = id => document.getElementById(id);

function create_card(cardStr)
{
    const div = document.createElement('div');
    div.className = 'card';

    if (cardStr === 'back')
    {
        div.classList.add('back');
        return div;
    }

    const suit = cardStr.slice(-1).toLowerCase();
    const rank = cardStr.slice(0, -1).toUpperCase();

    const col  = RANK_COL[rank];
    const row  = SUIT_ROW[suit];

    div.style.backgroundPosition = `-${col * 48}px -${row * 64}px`;
    return div;
}

const FICHA_BASE = [ [0,0], [0,1], [0,2], [0,3], 
                     [192,0], [192,1], [192,2], [192,3] ];

function create_money_token(tipo, variante)
{
    const div = document.createElement('div');
    div.className = 'ficha';

    const [xBase, fila] = FICHA_BASE[tipo];
    const x = xBase + variante * 48;
    const y = fila * 48;
    div.style.backgroundPosition = `-${x}px -${y}px`;

    return div;
}

const DENOMS = [ { valor: 25000, tipo:7 },
                 { valor: 5000, tipo:6 },
                 { valor: 1000, tipo:5 },
                 { valor: 500, tipo:4 },
                 { valor: 100, tipo:3 },
                 { valor: 25, tipo:2 },
                 { valor: 10, tipo:1 },
                 { valor: 1, tipo:0 } ];

function render_tokens(contenedor, monto)
{
    contenedor.innerHTML = '';

    let resto = monto, current_tokens = 0;

    for (const { valor, tipo } of DENOMS)
    {
        if (current_tokens >= 8 || resto <= 0)
            break;

        const cant = Math.floor(resto / valor);

        if (cant > 0)
        {
            contenedor.appendChild(create_money_token(tipo, Math.min(cant - 1, 3)));
            resto -= cant * valor;
            current_tokens++;
        }
    }
}

const BOTON_IMG = {
    'Apostar':'assets/boton_apostar.png',
    'Subir':  'assets/boton_apostar.png',
    'Igualar':'assets/boton_igualar.png',
    'Pasar':  'assets/boton_pasar.png',
    'Retirarse':'assets/boton_retirar.png',
};

function renderEstado(data)
{
    const esperandoDiv = document.getElementById('esperando-overlay');
    if (data.esperando)
    {
        esperandoDiv.style.display = 'flex';
        esperandoDiv.querySelector('.esperando-texto').textContent = data.mensaje;
        return;
    }
    else
    {
        esperandoDiv.style.display = 'none';
    }

    el('continuar').hidden = !data.ganador;
    el('btn-reinicio').style.display = data.puedeVotar ? 'block' : 'none';
    el('btn-reinicio-total').style.display = data.finalizada ? 'block' : 'none';
    el('texto-espera-reinicio').style.display = data.finalizada ? 'none' : 'block';
    el('texto-espera-reinicio').textContent = `Votos para la próxima ronda: ${data.votos}/${data.vivos}`;

    const yo = data.jugadores.find(j => j.id === data.jugador_id_actual);

    el('detalle').textContent = `${data.mesa.fase} · Apuesta actual: ${data.mesa.apuesta} · Tu apuesta: ${yo.apuesta}`;
    const rivales = data.jugadores.filter(j => j.id !== data.jugador_id_actual);

    const rivalesDiv = document.getElementById('rivales');
    rivalesDiv.innerHTML = '';
    rivales.forEach(r => {
        const box = document.createElement('div');
        box.className = 'rival-box';

        const nombre = document.createElement('div');
        nombre.className = 'rival-nombre';
        nombre.textContent = r.nombre + (r.retirado ? ' (retirado)' : '');

        const dinero = document.createElement('div');
        dinero.className = 'rival-dinero';
        dinero.textContent = `${r.dinero} fichas · apuesta ${r.apuesta}`;

        const cartas = document.createElement('div');
        cartas.className = 'rival-cartas';

        r.cartas.forEach(c => cartas.appendChild(create_card(c)));

        box.append(nombre, dinero, cartas);
        rivalesDiv.appendChild(box);
    });

    document.getElementById('pot').textContent = data.mesa.pot;
    const cartasMesa = document.getElementById('cartas-mesa');
    Array.from(cartasMesa.children).forEach((posicion, i) => {
        const carta = data.mesa.cartas[i];
        if (posicion.dataset.carta === carta) return;
        posicion.replaceChildren();
        if (carta) {
            posicion.appendChild(create_card(carta));
            posicion.dataset.carta = carta;
        } else {
            delete posicion.dataset.carta;
        }
    });

    document.getElementById('nombre-jugador').textContent = yo.nombre;
    document.getElementById('dinero-jugador').textContent = yo.dinero;

    const cartasJugador = document.getElementById('cartas-jugador');
    cartasJugador.innerHTML = '';

    (yo.cartas || []).slice(0, 2).forEach(c => cartasJugador.appendChild(create_card(c)));

    render_tokens(document.getElementById('fichas-display'), yo.dinero);

    const accionesDiv = document.getElementById('acciones');
    accionesDiv.innerHTML = '';
    if (data.ganador) {
        for (const premio of data.premios) {
            const linea = document.createElement('div');
            linea.textContent = premio.nombre + ' ganó ' + premio.fichas + ' fichas';
            accionesDiv.appendChild(linea);
        }
        return;
    }
    if (data.turno_id === data.jugador_id_actual)
    {
        (data.opciones || []).forEach(op => {
        const btn = document.createElement('button');
        const imgSrc = BOTON_IMG[op];
        
        if (imgSrc && op !== 'Subir') btn.style.backgroundImage = `url('${imgSrc}')`;
        else btn.textContent = op === 'AllIn' ? 'All-in' : op;
        btn.setAttribute('aria-label', op);
        btn.style.backgroundSize   = '112px 64px';
        btn.style.backgroundRepeat = 'no-repeat';
        btn.title = op;

        btn.onclick = () => enviarAccion(op);
        accionesDiv.appendChild(btn);
        });
    }
    else
    {
        const msg = document.createElement('div');
        msg.id = 'turno-msg';
        msg.textContent = 'Turno de ' + data.jugadores[data.turno_id].nombre;
        accionesDiv.appendChild(msg);
    }
}

function mostrar(datos) {
    if (ultimo && datos.version < ultimo.version) return;
    ultimo = datos;
    renderEstado(datos);
}

async function actualizar() {
    try {
        const datos = await api('messages');
        mostrar(datos);
        if (el('aviso').dataset.red) {
            el('aviso').textContent = '';
            delete el('aviso').dataset.red;
        }
    } catch (e) {
        el('aviso').textContent = 'Sin conexión. Reintentando…';
        el('aviso').dataset.red = '1';
    }
    setTimeout(actualizar, 1000);
}

async function enviarAccion(op) {
    if (enviando || !ultimo) return;
    const version = ultimo.version;
    let accion = op.toLowerCase();
    if (op === 'Apostar' || op === 'Subir') {
        const yo = ultimo.jugadores[ultimo.jugador_id_actual];
        const max = yo.apuesta + yo.dinero;
        const minimo = Math.min(max, ultimo.mesa.apuesta + ultimo.mesa.minima);
        const entrada = prompt(`Apuesta TOTAL de la ronda (entre ${minimo} y ${max} fichas)`, minimo);
        if (entrada === null) return;
        const n = Number(entrada);
        if (!Number.isInteger(n) || n < minimo || n > max) {
            el('aviso').textContent = 'Cantidad fuera del rango permitido.';
            return;
        }
        accion += ' ' + n;
    }
    enviando = true;
    el('aviso').textContent = '';
    try { mostrar(await api('decision', {accion, version})); }
    catch (e) { el('aviso').textContent = e.message; }
    finally { enviando = false; }
}

async function salir() {
    if (ultimo && !ultimo.esperando && !ultimo.finalizada &&
        !confirm('Si sales, la partida se cerrará para los cuatro jugadores. ¿Salir?')) return;
    try {
        await api('salir', {});
        sessionStorage.removeItem('mesa-sesion');
        location.replace('/');
    } catch (e) { el('aviso').textContent = e.message; }
}

function ajustarMesa() {
    const escala = Math.min(innerWidth / 1920, innerHeight / 1080);
    document.body.style.transform = `translate(-50%, -50%) scale(${escala})`;
}
el('btn-reinicio').onclick = () => enviarAccion('siguiente');
el('btn-reinicio-total').onclick = salir;
el('salir').onclick = salir;
addEventListener('resize', ajustarMesa);
ajustarMesa();
actualizar();
