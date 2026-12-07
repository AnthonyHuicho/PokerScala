package poker

import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64
import scala.util.Try

object Protocolo:
  def codificar(texto: String): String = Base64.getEncoder.encodeToString(texto.getBytes(UTF_8))
  def decodificar(texto: String): String = new String(Base64.getDecoder.decode(texto), UTF_8)
  def mensaje(tipo: String, texto: String): String = s"$tipo\t${codificar(texto)}"
  def accion(texto: String): Option[Accion] = texto.trim.toLowerCase.split("\\s+").toList match
    case List("pasar") => Some(Accion.Pasar)
    case List("igualar") => Some(Accion.Igualar)
    case List("retirarse") => Some(Accion.Retirarse)
    case List("allin") => Some(Accion.AllIn)
    case List("apostar", n) => Try(n.toInt).toOption.map(Accion.Apostar.apply)
    case List("subir", n) => Try(n.toInt).toOption.map(Accion.Subir.apply)
    case _ => None

  def vista(m: Mesa, id: Int, votos: Set[Int]): String =
    val filas = m.jugadores.map { j =>
      val revelar = j.id == id || (m.liquidada && m.fase == Fase.Showdown && !j.retirado)
      val cartas = if revelar then j.cartas.mkString(", ") else "[ocultas]"
      val estado = if j.retirado then "retirado" else if j.allIn then "all-in" else "activo"
      s"${j.id + 1}. ${j.nombre}: ${j.fichas} fichas | apuesta ${j.apuestaRonda} | $estado | $cartas"
    }
    val resumen = if m.liquidada then
      val jugadas = m.resultados.toVector.sortBy(_._1).map((i, mano) => s"${m.jugadores(i).nombre}: ${mano.nombre}")
      val pagos = m.repartos.flatMap(r => r.pagos.map((i, n) =>
        s"${m.jugadores(i).nombre} recibe $n${if r.devolucion then " (devolución)" else ""}"))
      val finalPartida = Motor.ganadorFinal(m).map(j => s"GANADOR FINAL: ${j.nombre}")
      (jugadas ++ pagos ++ finalPartida.toVector :+
        (if finalPartida.nonEmpty then "Partida terminada. Escribe salir."
         else s"Escribe siguiente para votar otra mano (${votos.size}/${m.jugadores.count(_.fichas > 0)})." )).mkString("\n")
    else s"Turno: ${m.jugadores(m.turno).nombre}${if m.turno == id then " (TU TURNO)" else ""}"
    (Vector(s"Mano ${m.numeroMano} | ${m.fase} | Pozo: ${m.pozo} | Apuesta: ${m.apuestaActual}",
      s"Tu asiento: ${id + 1} | Dealer: ${m.dealer + 1} | Ciegas: ${m.ciegaPequena + 1}/${m.ciegaGrande + 1}",
      s"Comunitarias: ${m.comunitarias.mkString(", ")}") ++ filas :+ resumen).mkString("\n")
