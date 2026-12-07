package poker

enum Palo:
  case Corazones, Diamantes, Treboles, Picas

case class Carta(valor: Int, palo: Palo):
  require(valor >= 2 && valor <= 14)

enum Fase:
  case Espera, Preflop, Flop, Turn, River, Showdown

enum Accion:
  case Pasar, Igualar, Retirarse, AllIn
  case Apostar(cantidad: Int)
  case Subir(cantidad: Int)

case class Jugador(
    id: Int,
    nombre: String,
    fichas: Int = 1000,
    cartas: Vector[Carta] = Vector.empty,
    apuestaRonda: Int = 0,
    aporteMano: Int = 0,
    retirado: Boolean = false,
    allIn: Boolean = false
)

case class Mesa(
    jugadores: Vector[Jugador],
    mazo: Vector[Carta],
    comunitarias: Vector[Carta] = Vector.empty,
    pozo: Int = 0,
    apuestaActual: Int = 0,
    turno: Int = 0,
    fase: Fase = Fase.Espera,
    pendientes: Set[Int] = Set.empty,
    subidaMinima: Int = 20,
    puedenSubir: Set[Int] = Set.empty,
    ganador: Option[Int] = None,
    dealer: Int = 0,
    resultados: Map[Int, ManoEvaluada] = Map.empty,
    repartos: Vector[Reparto] = Vector.empty,
    liquidada: Boolean = false,
    numeroMano: Int = 1,
    ciegaPequena: Int = 1,
    ciegaGrande: Int = 2
)
