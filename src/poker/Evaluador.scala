package poker

case class ManoEvaluada(nombre: String, categoria: Int, desempate: Vector[Int], cartas: Vector[Carta]):
  // Cada posición ocupa una cifra en base 15: primero categoría, luego kickers.
  val puntuacion: Long =
    (Vector(categoria) ++ desempate.padTo(5, 0)).foldLeft(0L)((a, n) => a * 15 + n)

object Evaluador:
  def mejorMano(cartas: Vector[Carta]): ManoEvaluada =
    require(cartas.size >= 5 && cartas.size <= 7, "Se necesitan entre 5 y 7 cartas")
    require(cartas.distinct.size == cartas.size, "Hay cartas duplicadas")
    cartas.combinations(5).map(evaluarCinco).maxBy(_.puntuacion)

  private def evaluarCinco(cartas: Vector[Carta]): ManoEvaluada =
    val valores = cartas.map(_.valor).sorted.reverse
    val grupos = valores.groupBy(identity).toVector
      .map((valor, lista) => (lista.size, valor))
      .sortBy((cantidad, valor) => (-cantidad, -valor))
    val frecuencias = grupos.map(_._1)
    val orden = grupos.map(_._2)
    val color = cartas.map(_.palo).distinct.size == 1
    val distintos = valores.distinct
    val altaEscalera =
      if distintos == Vector(14, 5, 4, 3, 2) then 5
      else if distintos.size == 5 && distintos.head - distintos.last == 4 then distintos.head
      else 0
    val (nombre, categoria, claves) =
      if color && altaEscalera > 0 then
        (if altaEscalera == 14 then "Escalera real" else "Escalera de color", 8, Vector(altaEscalera))
      else if frecuencias == Vector(4, 1) then ("Póker", 7, orden)
      else if frecuencias == Vector(3, 2) then ("Full", 6, orden)
      else if color then ("Color", 5, valores)
      else if altaEscalera > 0 then ("Escalera", 4, Vector(altaEscalera))
      else if frecuencias == Vector(3, 1, 1) then ("Trío", 3, orden)
      else if frecuencias == Vector(2, 2, 1) then ("Doble pareja", 2, orden)
      else if frecuencias == Vector(2, 1, 1, 1) then ("Pareja", 1, orden)
      else ("Carta alta", 0, valores)
    ManoEvaluada(nombre, categoria, claves, cartas)
