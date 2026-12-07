package poker

case class JugadorVisible(id: Int, nombre: String, fichas: Int, apuesta: Int,
    retirado: Boolean, allIn: Boolean, cartas: Vector[Option[Carta]])
case class VistaGrafica(id: Int, mano: Int, fase: String, pozo: Int, apuesta: Int,
    turno: Int, dealer: Int, liquidada: Boolean, finalizada: Boolean,
    puedeSubir: Boolean, voto: Boolean, comunitarias: Vector[Carta],
    jugadores: Vector[JugadorVisible], resumen: String)

object VistaGrafica:
  private def carta(c: Carta): String = s"${c.valor}:${c.palo.ordinal}"
  private def leerCarta(s: String): Carta =
    val p = s.split(":")
    Carta(p(0).toInt, Palo.fromOrdinal(p(1).toInt))
  def codificar(m: Mesa, id: Int, votos: Set[Int]): String =
    val cabecera = Vector(id.toString, m.numeroMano.toString, m.fase.toString,
      m.pozo.toString, m.apuestaActual.toString, m.turno.toString, m.dealer.toString,
      m.liquidada.toString, Motor.ganadorFinal(m).nonEmpty.toString,
      m.puedenSubir.contains(id).toString, votos.contains(id).toString).mkString("\t")
    val jugadores = m.jugadores.map { j =>
      val visible = j.id == id || (m.liquidada && m.fase == Fase.Showdown && !j.retirado)
      val cartas = j.cartas.map(c => if visible then carta(c) else "?").mkString(",")
      Vector(j.id.toString, Protocolo.codificar(j.nombre), j.fichas.toString,
        j.apuestaRonda.toString, j.retirado.toString, j.allIn.toString, cartas).mkString("\t")
    }
    (Vector(cabecera, m.comunitarias.map(carta).mkString(",")) ++ jugadores :+
      Protocolo.codificar(Protocolo.vista(m, id, votos))).mkString("\n")

  def leer(texto: String): VistaGrafica =
    val lineas = texto.split("\n", -1)
    require(lineas.length == 7, "Estado gráfico inválido")
    val h = lineas(0).split("\t")
    val comunes = if lineas(1).isEmpty then Vector.empty else lineas(1).split(",").toVector.map(leerCarta)
    val jugadores = lineas.slice(2, 6).toVector.map { linea =>
      val j = linea.split("\t", -1)
      val cartas = if j(6).isEmpty then Vector.empty else j(6).split(",").toVector.map(s =>
        if s == "?" then None else Some(leerCarta(s)))
      JugadorVisible(j(0).toInt, Protocolo.decodificar(j(1)), j(2).toInt,
        j(3).toInt, j(4).toBoolean, j(5).toBoolean, cartas)
    }
    VistaGrafica(h(0).toInt, h(1).toInt, h(2), h(3).toInt, h(4).toInt,
      h(5).toInt, h(6).toInt, h(7).toBoolean, h(8).toBoolean,
      h(9).toBoolean, h(10).toBoolean, comunes, jugadores, Protocolo.decodificar(lineas(6)))
