package poker

@main def probarPartida(): Unit =
  val mazo = Mazo.crear()
  def siguiente(m: Mesa, cartas: Vector[Carta] = mazo): Mesa =
    Motor.siguienteMano(m, cartas).fold(e => throw new AssertionError(e), identity)
  val nombres = Vector("Ana", "Luis", "Eva", "Leo")
  val inicial = Motor.iniciar(nombres, mazo)
  assert(Motor.iniciar(nombres, mazo) == inicial)
  assert(Motor.iniciar(nombres, mazo.reverse).jugadores.map(_.cartas) != inicial.jugadores.map(_.cartas))
  assert(Motor.siguienteMano(inicial, mazo).isLeft)
  var m = inicial
  for _ <- 0 until 3 do
    m = Motor.aplicarAccion(m, m.turno, Accion.Retirarse).toOption.get
  val fichas = m.jugadores.map(_.fichas)
  val segunda = siguiente(m)
  assert(siguiente(m) == segunda)
  assert(segunda.numeroMano == 2 && segunda.dealer == 1)
  assert(segunda.ciegaPequena == 2 && segunda.ciegaGrande == 3 && segunda.turno == 0)
  assert(segunda.jugadores.map(j => j.fichas + j.aporteMano) == fichas)
  assert(segunda.pozo == 30 && segunda.comunitarias.isEmpty && segunda.resultados.isEmpty)
  assert(segunda.jugadores.flatMap(_.cartas).distinct.size == 8)

  def escenario(saldos: Vector[Int], dealer: Int): Mesa =
    inicial.copy(jugadores = inicial.jugadores.zip(saldos).map((j, n) => j.copy(fichas = n)),
      pozo = 0, liquidada = true, dealer = dealer)
  val tres = siguiente(escenario(Vector(1000, 0, 1500, 1500), 0))
  assert(tres.dealer == 2 && tres.ciegaPequena == 3 && tres.ciegaGrande == 0)
  assert(tres.jugadores(1).cartas.isEmpty && tres.jugadores(1).retirado)
  assert(!tres.pendientes.contains(1))

  var dos = siguiente(escenario(Vector(2000, 0, 2000, 0), 3))
  assert(dos.dealer == 0 && dos.ciegaPequena == 0 && dos.ciegaGrande == 2 && dos.turno == 0)
  dos = Motor.aplicarAccion(dos, 0, Accion.Igualar).toOption.get
  dos = Motor.aplicarAccion(dos, 2, Accion.Pasar).toOption.get
  assert(dos.fase == Fase.Flop && dos.turno == 2)
  val corta = siguiente(escenario(Vector(3995, 0, 5, 0), 3))
  assert(corta.jugadores(2).allIn && corta.pozo == 15 && corta.apuestaActual == 20)
  val cerrada = Motor.aplicarAccion(corta, corta.turno, Accion.Igualar).toOption.get
  assert(cerrada.liquidada && cerrada.jugadores.map(_.fichas).sum == 4000)
  val ambosCortos = siguiente(escenario(Vector(4, 0, 3, 0), 3))
  assert(ambosCortos.liquidada && ambosCortos.jugadores.map(_.fichas).sum == 7)
  val finalizada = escenario(Vector(0, 4000, 0, 0), 0)
  assert(Motor.ganadorFinal(finalizada).exists(_.id == 1))
  assert(Motor.siguienteMano(finalizada, mazo).isLeft)

  
  var partida = Motor.iniciar(nombres, Mazo.barajar())
  var manos = 0
  while Motor.ganadorFinal(partida).isEmpty && manos < 500 do
    while !partida.liquidada do
      partida = Motor.aplicarAccion(partida, partida.turno, Accion.AllIn).toOption.get
    assert(partida.jugadores.map(_.fichas).sum == 4000)
    manos += 1
    if Motor.ganadorFinal(partida).isEmpty then partida = siguiente(partida, Mazo.barajar())
  assert(Motor.ganadorFinal(partida).nonEmpty)
  println("Pruebas correctas: rotación, fichas, eliminados, dos jugadores, ciegas cortas y ganador final.")
