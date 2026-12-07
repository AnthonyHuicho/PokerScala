package poker

@main def probarEvaluador(): Unit =
  def cartas(texto: String): Vector[Carta] = texto.split(" ").toVector.map { codigo =>
    val palo = codigo.last match
      case 'h' => Palo.Corazones
      case 'd' => Palo.Diamantes
      case 'c' => Palo.Treboles
      case 's' => Palo.Picas
    Carta(codigo.init.toInt, palo)
  }
  def mano(texto: String) = Evaluador.mejorMano(cartas(texto))
  val categorias = Vector(
    "14h 11d 9c 5s 2h", "9h 9d 14c 5s 2h", "9h 9d 5c 5s 2h",
    "9h 9d 9c 5s 2h", "14h 2d 3c 4s 5h", "14h 11h 9h 5h 2h",
    "9h 9d 9c 5s 5h", "9h 9d 9c 9s 2h", "9h 8h 7h 6h 5h")
  categorias.zipWithIndex.foreach((texto, categoria) => assert(mano(texto).categoria == categoria))
  assert(mano("14h 13h 12h 11h 10h").nombre == "Escalera real")
  assert(mano("14h 13d 12h 11h 10h").categoria == 4)
  assert(mano("2h 3d 4c 5s 6h").puntuacion > mano("14h 2d 3c 4s 5h").puntuacion)
  assert(mano("3h 3d 14c 12s 9h").puntuacion > mano("2h 2d 14c 13s 12h").puntuacion)
  assert(mano("9h 9d 14c 12s 8h").puntuacion > mano("9c 9s 14d 11s 10h").puntuacion)
  assert(mano("14h 14d 14c 13s 13h 2d 2c").desempate == Vector(14, 13))
  assert(mano("14h 14d 13c 13s 12h 12d 2c").desempate == Vector(14, 13, 12))

  def mesa(comunes: String, manos: Vector[String], aportes: Vector[Int], retirados: Set[Int] = Set.empty): Mesa =
    val jugadores = manos.zipWithIndex.map { case (texto, id) =>
      Jugador(id, s"Jugador ${id + 1}", fichas = 1000 - aportes(id),
        cartas = cartas(texto), aporteMano = aportes(id), retirado = retirados.contains(id))
    }
    Mesa(jugadores, Vector.empty, comunitarias = cartas(comunes),
      pozo = aportes.sum, fase = Fase.Showdown)
  def verificar(m: Mesa): Mesa =
    val finalizada = Repartidor.liquidar(m)
    assert(finalizada.pozo == 0 && finalizada.liquidada)
    assert(finalizada.jugadores.map(_.fichas).sum == 4000)
    assert(Repartidor.liquidar(finalizada) == finalizada)
    finalizada

  // La mano que mostró el usuario: pareja de ochos gana el pozo de 4000.
  val ejemplo = verificar(mesa("3h 13s 6s 8c 5d",
    Vector("9c 2h", "13d 10d", "14s 8d", "3c 2c"), Vector.fill(4)(1000)))
  assert(ejemplo.jugadores(1).fichas == 4000) // Pareja de reyes supera ochos y treses.

  val secundarios = verificar(mesa("2h 3d 7c 9s 11h",
    Vector("14h 14d", "13h 13d", "12h 12d", "10h 10d"), Vector(100, 300, 500, 500)))
  assert(secundarios.repartos.map(_.cantidad) == Vector(400, 600, 400))
  assert(secundarios.repartos.map(_.pagos.head._1) == Vector(0, 1, 2))

  val empate = verificar(mesa("14h 13h 12h 11h 10h",
    Vector("2c 3c", "4c 5c", "6c 7c", "8c 9c"), Vector(1, 1, 1, 0), Set(2)))
  assert(empate.repartos.head.pagos == Vector(1 -> 2, 0 -> 1))

  val devolucion = verificar(mesa("2h 3d 7c 9s 11h",
    Vector("14h 14d", "13h 13d", "12h 12d", "10h 10d"), Vector(100, 200, 300, 500), Set(0)))
  assert(devolucion.repartos.last == Reparto(200, Vector(3 -> 200), true))
  assert(devolucion.repartos.filterNot(_.devolucion).forall(!_.pagos.exists(_._1 == 0)))
  println("Pruebas correctas: categorías, mejores cinco, desempates, as bajo, pozos secundarios, empates, devoluciones y conservación de fichas.")
