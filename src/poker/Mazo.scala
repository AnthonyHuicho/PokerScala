package poker

import scala.util.Random

object Mazo:
  def crear(): Vector[Carta] =
    for
      palo <- Palo.values.toVector
      valor <- 2 to 14
    yield Carta(valor, palo)

  def barajar(): Vector[Carta] =
    Random.shuffle(crear())

@main def probarMazo(): Unit =
  val mazo = Mazo.barajar()

  println(s"Cantidad de cartas: ${mazo.size}")
  println(s"Cartas diferentes: ${mazo.distinct.size}")

  val manos = mazo.take(8).grouped(2).toVector
  manos.zipWithIndex.foreach { case (cartas, indice) =>
    println(s"Jugador ${indice + 1}: ${cartas.mkString(", ")}")
  }
