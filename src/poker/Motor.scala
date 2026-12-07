package poker

object Motor:
  val CiegaPequena = 10
  val CiegaGrande = 20

  def iniciar(nombres: Vector[String]): Mesa =
    require(nombres.size == 4, "Se necesitan exactamente cuatro jugadores")
    require(nombres.forall(_.trim.nonEmpty), "Los nombres no pueden estar vacíos")
    val jugadores = nombres.zipWithIndex.map((nombre, id) => Jugador(id, nombre.trim))
    prepararMano(jugadores, 0, 1)

  def ganadorFinal(m: Mesa): Option[Jugador] =
    if !m.liquidada then None
    else
      val vivos = m.jugadores.filter(_.fichas > 0)
      if vivos.size == 1 then Some(vivos.head) else None

  def siguienteMano(m: Mesa): Either[String, Mesa] =
    if !m.liquidada then Left("Primero debes terminar la mano actual")
    else if ganadorFinal(m).nonEmpty then Left("La partida ya tiene un ganador final")
    else
      val vivos = m.jugadores.filter(_.fichas > 0).map(_.id).toSet
      Right(prepararMano(m.jugadores, siguienteAsiento(m.dealer, vivos), m.numeroMano + 1))

  private def siguienteAsiento(desde: Int, ids: Set[Int]): Int =
    (1 to 4).map(n => (desde + n) % 4).find(ids.contains).get

  private def prepararMano(anteriores: Vector[Jugador], dealer: Int, numero: Int): Mesa =
    val vivos = anteriores.filter(_.fichas > 0).map(_.id).toSet
    require(vivos.size >= 2, "Se necesitan al menos dos jugadores con fichas")
    val orden = (1 to 4).map(n => (dealer + n) % 4).filter(vivos.contains).toVector
    val mazo = Mazo.barajar()
    val jugadores = anteriores.map { j =>
      val posicion = orden.indexOf(j.id)
      val cartas = if posicion < 0 then Vector.empty else Vector(mazo(posicion), mazo(posicion + vivos.size))
      j.copy(cartas = cartas, apuestaRonda = 0, aporteMano = 0,
        retirado = posicion < 0, allIn = false)
    }
    // Con dos jugadores el dealer coloca la pequeña y actúa primero preflop.
    val pequena = if vivos.size == 2 then dealer else siguienteAsiento(dealer, vivos)
    val grande = siguienteAsiento(pequena, vivos)
    val inicial = Mesa(jugadores, mazo.drop(vivos.size * 2), fase = Fase.Preflop,
      dealer = dealer, numeroMano = numero, ciegaPequena = pequena, ciegaGrande = grande,
      pendientes = vivos, puedenSubir = vivos)
    val conPequena = aportar(inicial, pequena, math.min(CiegaPequena, jugadores(pequena).fichas))
    val conCiegas = aportar(conPequena, grande, math.min(CiegaGrande, jugadores(grande).fichas))
      .copy(apuestaActual = CiegaGrande)
    resolver(conCiegas, grande)

  private def aportar(m: Mesa, id: Int, cantidad: Int): Mesa =
    val j = m.jugadores(id)
    val nuevo = j.copy(fichas = j.fichas - cantidad,
      apuestaRonda = j.apuestaRonda + cantidad,
      aporteMano = j.aporteMano + cantidad, allIn = j.fichas == cantidad)
    m.copy(jugadores = m.jugadores.updated(id, nuevo), pozo = m.pozo + cantidad)

  private def habilitados(m: Mesa): Set[Int] =
    m.jugadores.filter(j => !j.retirado && !j.allIn).map(_.id).toSet

  def aplicarAccion(m: Mesa, jugadorId: Int, accion: Accion): Either[String, Mesa] =
    if m.fase == Fase.Espera || m.fase == Fase.Showdown || m.ganador.nonEmpty then
      return Left("La mano no admite acciones")
    if jugadorId != m.turno then return Left("No es el turno de ese jugador")
    val j = m.jugadores(jugadorId)
    if j.retirado || j.allIn then return Left("El jugador no puede actuar")
    val falta = m.apuestaActual - j.apuestaRonda
    var siguiente = m.copy(pendientes = m.pendientes - jugadorId,
      puedenSubir = m.puedenSubir - jugadorId)

    accion match
      case Accion.Retirarse =>
        siguiente = siguiente.copy(jugadores = siguiente.jugadores.updated(jugadorId, j.copy(retirado = true)))
      case Accion.Pasar =>
        if falta != 0 then return Left("Debes igualar la apuesta o retirarte")
      case Accion.Igualar =>
        if falta <= 0 then return Left("No hay una apuesta pendiente; puedes pasar")
        siguiente = aportar(siguiente, jugadorId, math.min(falta, j.fichas))
      case otra =>
        // Apostar y Subir reciben el TOTAL deseado en esta ronda.
        val total: Long = otra match
          case Accion.Apostar(n) =>
            if m.apuestaActual != 0 then return Left("Ya hay apuesta; utiliza subir")
            n.toLong
          case Accion.Subir(n) =>
            if m.apuestaActual == 0 then return Left("No hay apuesta; utiliza apostar")
            n.toLong
          case Accion.AllIn => j.apuestaRonda.toLong + j.fichas
          case _ => return Left("Acción desconocida")
        val disponible = j.apuestaRonda.toLong + j.fichas
        if total <= j.apuestaRonda || total > disponible then
          return Left("Cantidad inválida o fichas insuficientes")
        if total <= m.apuestaActual && otra != Accion.AllIn then
          return Left("La nueva apuesta debe superar la actual")
        val incremento = total - m.apuestaActual
        if incremento > 0 then
          if !m.puedenSubir.contains(jugadorId) then
            return Left("Una subida corta all-in no reabre tu derecho a subir")
          if incremento < m.subidaMinima && total != disponible then
            return Left(s"La subida mínima es ${m.subidaMinima}; o puedes ir all-in")
        siguiente = aportar(siguiente, jugadorId, (total - j.apuestaRonda).toInt)
        if incremento > 0 then
          val otros = habilitados(siguiente) - jugadorId
          siguiente = siguiente.copy(apuestaActual = total.toInt,
            pendientes = siguiente.pendientes ++ otros)
          if incremento >= m.subidaMinima then
            siguiente = siguiente.copy(subidaMinima = incremento.toInt, puedenSubir = otros)

    Right(resolver(siguiente, jugadorId))

  private def resolver(m: Mesa, ultimo: Int): Mesa =
    val activos = m.jugadores.filterNot(_.retirado)
    if activos.size == 1 then
      val ganador = activos.head
      return m.copy(jugadores = m.jugadores.updated(ganador.id,
        ganador.copy(fichas = ganador.fichas + m.pozo)), pozo = 0,
        ganador = Some(ganador.id), pendientes = Set.empty, puedenSubir = Set.empty,
        liquidada = true, repartos = Vector(Reparto(m.pozo, Vector(ganador.id -> m.pozo))))
    val disponibles = habilitados(m)
    val pendientes = m.pendientes.intersect(disponibles)
    // Si solo uno puede actuar y ya está igualado, no debe apostar contra sí mismo.
    val efectivos = if disponibles.size <= 1 then
      pendientes.filter(id => m.jugadores(id).apuestaRonda < m.apuestaActual)
    else pendientes
    if efectivos.isEmpty then avanzarFase(m)
    else
      val proximo = (1 to 4).map(n => (ultimo + n) % 4).find(efectivos.contains).get
      m.copy(turno = proximo, pendientes = efectivos)

  private def avanzarFase(m: Mesa): Mesa =
    val (fase, cantidad) = m.fase match
      case Fase.Preflop => (Fase.Flop, 3)
      case Fase.Flop => (Fase.Turn, 1)
      case Fase.Turn => (Fase.River, 1)
      case _ => (Fase.Showdown, 0)
    // Quemar una carta antes del flop, turn y river.
    val disponibles = if cantidad > 0 then m.mazo.drop(1) else m.mazo
    val nueva = m.copy(fase = fase,
      comunitarias = m.comunitarias ++ disponibles.take(cantidad),
      mazo = disponibles.drop(cantidad), apuestaActual = 0,
      subidaMinima = CiegaGrande,
      jugadores = m.jugadores.map(_.copy(apuestaRonda = 0)))
    val ids = habilitados(nueva)
    if fase == Fase.Showdown then Repartidor.liquidar(nueva)
    else if ids.size <= 1 then avanzarFase(nueva)
    else nueva.copy(turno = siguienteAsiento(m.dealer, ids),
      pendientes = ids, puedenSubir = ids)
