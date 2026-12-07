package poker

import scala.io.StdIn
import scala.util.Try

@main def jugarConsola(): Unit =
  var mesa = Motor.iniciar(Vector("Jugador 1", "Jugador 2", "Jugador 3", "Jugador 4"), Mazo.barajar())
  var continuar = true
  println("Póker local. Ciegas fijas: 10/20.")
  println("Esta consola compartida muestra todas las cartas para probar el motor.")
  println("apostar N y subir N indican el TOTAL de tu apuesta en la ronda.")
  while continuar do
    mesa = jugarManoConsola(mesa)
    if !mesa.liquidada then continuar = false
    else Motor.ganadorFinal(mesa) match
      case Some(jugador) =>
        println(s"¡Ganador final: ${jugador.nombre} con ${jugador.fichas} fichas!")
        continuar = false
      case None =>
        val eliminados = mesa.jugadores.filter(_.fichas == 0).map(_.nombre)
        if eliminados.nonEmpty then println(s"Sin fichas: ${eliminados.mkString(", ")}")
        print("Escribe siguiente para otra mano, o salir > ")
        var respuesta = Option(StdIn.readLine()).getOrElse("salir").trim.toLowerCase
        while respuesta != "siguiente" && respuesta != "salir" do
          print("Escribe siguiente o salir > ")
          respuesta = Option(StdIn.readLine()).getOrElse("salir").trim.toLowerCase
        if respuesta == "salir" then continuar = false
        else Motor.siguienteMano(mesa, Mazo.barajar()) match
          case Right(nueva) => mesa = nueva
          case Left(error) =>
            println(error)
            continuar = false

private def jugarManoConsola(inicial: Mesa): Mesa =
  var mesa = inicial
  var salir = false
  println(s"\n=== Mano ${mesa.numeroMano} ===")
  println(s"Dealer: ${mesa.jugadores(mesa.dealer).nombre}")
  println(s"Ciega pequeña: ${mesa.jugadores(mesa.ciegaPequena).nombre}; grande: ${mesa.jugadores(mesa.ciegaGrande).nombre}")
  while !salir && mesa.ganador.isEmpty && mesa.fase != Fase.Showdown do
    println(s"\n${mesa.fase} | Pozo: ${mesa.pozo} | Apuesta actual: ${mesa.apuestaActual}")
    println(s"Comunitarias: ${mesa.comunitarias.mkString(", ")}")
    mesa.jugadores.foreach { j =>
      println(s"${j.nombre}: ${j.fichas} fichas | apuesta ${j.apuestaRonda} | ${j.cartas.mkString(", ")} | retirado=${j.retirado} all-in=${j.allIn}")
    }
    println(s"Turno de ${mesa.jugadores(mesa.turno).nombre}")
    print("pasar / igualar / apostar N / subir N / allin / retirarse / salir > ")
    val entrada = Option(StdIn.readLine()).getOrElse("salir").trim.toLowerCase
    if entrada == "salir" then salir = true
    else
      val partes = entrada.split("\\s+").toList
      val accion = partes match
        case List("pasar") => Some(Accion.Pasar)
        case List("igualar") => Some(Accion.Igualar)
        case List("retirarse") => Some(Accion.Retirarse)
        case List("allin") => Some(Accion.AllIn)
        case List("apostar", n) => Try(n.toInt).toOption.map(Accion.Apostar.apply)
        case List("subir", n) => Try(n.toInt).toOption.map(Accion.Subir.apply)
        case _ => None
      accion match
        case None => println("Comando inválido")
        case Some(a) => Motor.aplicarAccion(mesa, mesa.turno, a) match
          case Left(error) => println(s"Error: $error")
          case Right(nueva) => mesa = nueva
  mesa.ganador.foreach(id => println(s"Ganó ${mesa.jugadores(id).nombre} por retirada de los demás."))
  if mesa.fase == Fase.Showdown then
    println(s"Comunitarias finales: ${mesa.comunitarias.mkString(", ")}")
    mesa.jugadores.filterNot(_.retirado).foreach { j =>
      val mano = mesa.resultados(j.id)
      println(s"${j.nombre}: ${mano.nombre} | mejores cinco: ${mano.cartas.mkString(", ")}")
    }
    mesa.repartos.zipWithIndex.foreach { case (reparto, indice) =>
      val titulo = if reparto.devolucion then "Devolución de apuesta no igualada"
        else if indice == 0 then "Pozo principal" else s"Pozo secundario $indice"
      println(s"$titulo: ${reparto.cantidad} fichas")
      reparto.pagos.foreach { case (id, cantidad) =>
        println(s"  ${mesa.jugadores(id).nombre} recibe $cantidad")
      }
    }
  if mesa.liquidada then
    println("Fichas finales:")
    mesa.jugadores.foreach(j => println(s"${j.nombre}: ${j.fichas}"))
  mesa
