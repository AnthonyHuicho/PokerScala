package poker

import java.awt.{Color, Dimension, Font, Graphics, Graphics2D, RenderingHints}
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import javax.swing.{ImageIcon, JPanel}

object ImagenesPoker:
  def cargar(nombre: String): BufferedImage =
    val recurso = Option(getClass.getResource(s"/assets/$nombre"))
      .getOrElse(throw new IllegalStateException(s"No se encontró la imagen $nombre"))
    ImageIO.read(recurso)
  lazy val cartas = cargar("Poker_cards.png")
  lazy val fichas = cargar("fiches_addon.png")
  def recorte(c: Option[Carta]): BufferedImage =
    val (columna, fila) = c match
      case None => (0, 4)
      case Some(carta) =>
        val fila = carta.palo match
          case Palo.Corazones => 0
          case Palo.Diamantes => 1
          case Palo.Picas => 2
          case Palo.Treboles => 3
        (if carta.valor == 14 then 0 else carta.valor - 1, fila)
    cartas.getSubimage(columna * 48, fila * 64, 48, 64)
  def boton(nombre: String): ImageIcon = new ImageIcon(cargar(nombre))

class MesaPanel extends JPanel:
  var vista: Option[VistaGrafica] = None
  setPreferredSize(new Dimension(1000, 580))
  setMinimumSize(new Dimension(750, 435))
  override def paintComponent(original: Graphics): Unit =
    super.paintComponent(original)
    val g = original.create().asInstanceOf[Graphics2D]
    try
      g.scale(getWidth / 1000.0, getHeight / 580.0)
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      g.setColor(new Color(15, 23, 33)); g.fillRect(0, 0, 1000, 580)
      g.setColor(new Color(97, 61, 36)); g.fillRoundRect(100, 90, 800, 380, 230, 230)
      g.setColor(new Color(22, 92, 68)); g.fillRoundRect(112, 102, 776, 356, 220, 220)
      def texto(s: String, x: Int, y: Int, tamano: Int = 16, color: Color = Color.WHITE): Unit =
        g.setColor(color); g.setFont(new Font("SansSerif", Font.BOLD, tamano)); g.drawString(s, x, y)
      def carta(c: Option[Carta], x: Int, y: Int): Unit =
        g.drawImage(ImagenesPoker.recorte(c), x, y, 60, 80, null)
      vista match
        case None =>
          texto("PÓKER · CUATRO JUGADORES", 310, 255, 25)
          texto("Conéctate y espera a que se complete la mesa", 295, 290)
        case Some(v) =>
          texto(s"MANO ${v.mano} · ${v.fase.toUpperCase}", 25, 30, 18)
          texto(if v.liquidada then "MANO TERMINADA" else s"TURNO: ${v.jugadores(v.turno).nombre}", 25, 55, 15, new Color(255, 216, 120))
          texto(s"POZO: ${v.pozo}", 420, 232, 20)
          texto(s"Apuesta actual: ${v.apuesta}", 415, 345, 15)
          for i <- 0 until 5 do
            val x = 330 + i * 68
            if i < v.comunitarias.size then carta(Some(v.comunitarias(i)), x, 240)
            else
              g.setColor(new Color(90, 145, 119)); g.drawRoundRect(x, 240, 60, 80, 8, 8)
          val posiciones = Vector((400, 405), (25, 195), (400, 65), (775, 195))
          posiciones.zipWithIndex.foreach { case ((x, y), relativo) =>
            val j = v.jugadores((v.id + relativo) % 4)
            val activo = !v.liquidada && j.id == v.turno
            g.setColor(if activo then new Color(234, 190, 78) else new Color(38, 51, 63))
            g.fillRoundRect(x - 8, y - 8, 208, 155, 18, 18)
            g.setColor(new Color(25, 35, 46)); g.fillRoundRect(x - 5, y - 5, 202, 149, 15, 15)
            val nombre = if j.nombre.length > 17 then j.nombre.take(16) + "…" else j.nombre
            texto(s"$nombre${if j.id == v.id then " (TÚ)" else ""}", x, y + 14, 14)
            j.cartas.zipWithIndex.foreach((c, i) => carta(c, x + 27 + i * 65, y + 24))
            g.drawImage(ImagenesPoker.fichas.getSubimage(0, 0, 32, 48), x, y + 106, 22, 33, null)
            texto(s"${j.fichas} fichas · apuesta ${j.apuesta}", x + 25, y + 124, 12)
            val estado = if j.cartas.isEmpty then "ELIMINADO" else if j.retirado then "RETIRADO" else if j.allIn then "ALL-IN" else ""
            texto(s"${if j.id == v.dealer then "DEALER  " else ""}$estado", x + 25, y + 140, 11, new Color(255, 216, 120))
          }
    finally g.dispose()
