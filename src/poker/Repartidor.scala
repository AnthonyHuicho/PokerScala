package poker

case class Reparto(cantidad: Int, pagos: Vector[(Int, Int)], devolucion: Boolean = false)

object Repartidor:
  def liquidar(m: Mesa): Mesa =
    if m.liquidada then return m
    require(m.fase == Fase.Showdown, "La mano debe estar en showdown")
    require(m.comunitarias.size == 5, "Faltan cartas comunitarias")
    require(m.jugadores.map(_.aporteMano).sum == m.pozo, "El pozo no coincide con los aportes")
    val cartas = m.jugadores.flatMap(_.cartas) ++ m.comunitarias
    require(cartas.distinct.size == cartas.size, "Hay cartas duplicadas en la mesa")
    val resultados = m.jugadores.filterNot(_.retirado).map { j =>
      j.id -> Evaluador.mejorMano(j.cartas ++ m.comunitarias)
    }.toMap
    val niveles = m.jugadores.map(_.aporteMano).filter(_ > 0).distinct.sorted
    var anterior = 0
    var jugadores = m.jugadores
    val repartos = niveles.map { nivel =>
      val aportantes = m.jugadores.filter(_.aporteMano >= nivel)
      val cantidad = (nivel - anterior) * aportantes.size
      anterior = nivel
      val devolucion = aportantes.size == 1
      val ganadores = if devolucion then Vector(aportantes.head.id)
      else
        val elegibles = aportantes.filterNot(_.retirado)
        require(elegibles.nonEmpty, "Pozo sin jugadores elegibles")
        val mejor = elegibles.map(j => resultados(j.id).puntuacion).max
        elegibles.filter(j => resultados(j.id).puntuacion == mejor).map(_.id)
      // Las fichas indivisibles se entregan por orden a la izquierda del dealer.
      val ordenados = ganadores.sortBy(id => (id - m.dealer - 1 + m.jugadores.size) % m.jugadores.size)
      val pagos = ordenados.zipWithIndex.map { case (id, indice) =>
        val pago = cantidad / ordenados.size + (if indice < cantidad % ordenados.size then 1 else 0)
        val posicion = jugadores.indexWhere(_.id == id)
        jugadores = jugadores.updated(posicion, jugadores(posicion).copy(fichas = jugadores(posicion).fichas + pago))
        id -> pago
      }
      Reparto(cantidad, pagos, devolucion)
    }
    m.copy(jugadores = jugadores, pozo = 0, resultados = resultados,
      repartos = repartos, liquidada = true, pendientes = Set.empty, puedenSubir = Set.empty)
