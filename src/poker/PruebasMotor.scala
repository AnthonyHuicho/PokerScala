package poker

@main def probarMotor(): Unit =
  def nueva = Motor.iniciar(Vector("Ana", "Luis", "Eva", "Leo"), Mazo.crear())
  def actuar(m: Mesa, a: Accion): Mesa =
    Motor.aplicarAccion(m, m.turno, a).fold(e => throw new AssertionError(e), identity)
  def conservar(m: Mesa): Unit =
    assert(m.jugadores.map(_.fichas).sum + m.pozo == 4000)
    assert(m.jugadores.forall(_.fichas >= 0))
  val inicial = nueva
  assert(inicial.pozo == 30 && inicial.turno == 3)
  assert(inicial.jugadores(1).fichas == 990 && inicial.jugadores(2).fichas == 980)
  assert(Motor.aplicarAccion(inicial, 0, Accion.Igualar).isLeft)
  assert(Motor.aplicarAccion(inicial, 3, Accion.Pasar).isLeft)
  assert(Motor.aplicarAccion(inicial, 3, Accion.Subir(-5)).isLeft)
  assert(Motor.aplicarAccion(inicial, 3, Accion.Subir(30)).isLeft)
  assert(Motor.aplicarAccion(inicial, 3, Accion.Subir(2000)).isLeft)
  var m = inicial
  for _ <- 0 until 3 do m = actuar(m, Accion.Igualar)
  assert(m.fase == Fase.Preflop && m.turno == 2)
  m = actuar(m, Accion.Pasar)
  assert(m.fase == Fase.Flop && m.comunitarias.size == 3 && m.pozo == 80)
  m = actuar(m, Accion.Apostar(40))
  assert(m.apuestaActual == 40)
  for _ <- 0 until 3 do m = actuar(m, Accion.Igualar)
  assert(m.fase == Fase.Turn && m.pozo == 240)
  for _ <- 0 until 8 do m = actuar(m, Accion.Pasar)
  assert(m.fase == Fase.Showdown && m.comunitarias.size == 5)
  conservar(m)
  var folds = nueva
  for _ <- 0 until 3 do folds = actuar(folds, Accion.Retirarse)
  assert(folds.ganador.contains(2) && folds.pozo == 0)
  conservar(folds)
  var allins = nueva
  for _ <- 0 until 4 do allins = actuar(allins, Accion.AllIn)
  assert(allins.fase == Fase.Showdown && allins.pozo == 0 && allins.liquidada)
  assert(allins.repartos.map(_.cantidad).sum == 4000)
  conservar(allins)
  val repartidas = allins.jugadores.flatMap(_.cartas) ++ allins.comunitarias
  assert(repartidas.distinct.size == 13)
  println("Pruebas correctas: ciegas, turnos, validaciones, fases, retiradas, all-in y conservación de fichas.")
