package com.prof18.feedflow.desktop.ui

import androidx.compose.ui.awt.ComposeWindow
import com.formdev.flatlaf.FlatLightLaf
import org.junit.Test
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Graphics
import java.awt.image.BufferedImage
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.JRootPane
import javax.swing.RepaintManager
import javax.swing.SwingUtilities
import javax.swing.UIManager
import kotlin.test.assertEquals

class WindowsTitleBarBufferingTest {

    @Test
    fun `title bar buttons keep the title bar behind them after a hover`() = SwingUtilities.invokeAndWait {
        val previousLookAndFeel = UIManager.getLookAndFeel()
        UIManager.setLookAndFeel(FlatLightLaf())
        UIManager.put("TitlePane.unifiedBackground", false)
        UIManager.put("TitlePane.inactiveBackground", Color.GREEN)
        UIManager.put("TitlePane.background", Color.GREEN)
        val window = ComposeWindow()
        try {
            // FlatLaf draws its title bar only on Windows by default, so ask for it on every OS.
            window.isUndecorated = true
            window.rootPane.windowDecorationStyle = JRootPane.FRAME
            window.setSize(400, 200)
            window.enableTitleBarBuffering()
            window.addNotify()
            window.validate()
            val buttons = window.rootPane.descendants().filterIsInstance<JButton>().filter { it.width > 0 }.toList()
            assertEquals(3, buttons.size)

            buttons.forEach { button ->
                button.model.isRollover = true
                window.rootPane.paintToImage()
                button.model.isRollover = false
            }

            val painted = window.rootPane.paintToImage()
            buttons.forEach { button ->
                val corner = SwingUtilities.convertPoint(button, 2, 2, window.rootPane)
                assertEquals(Color.GREEN, Color(painted.getRGB(corner.x, corner.y)), "background behind a button")
            }
        } finally {
            window.dispose()
            UIManager.put("TitlePane.unifiedBackground", null)
            UIManager.put("TitlePane.background", null)
            UIManager.put("TitlePane.inactiveBackground", null)
            UIManager.setLookAndFeel(previousLookAndFeel)
        }
    }

    private fun Container.descendants(): Sequence<Component> =
        components.asSequence().flatMap { sequenceOf(it) + ((it as? Container)?.descendants() ?: emptySequence()) }

    // Swing uses its off-screen buffers only during a repaint, so the root pane is painted from inside one.
    private fun JRootPane.paintToImage(): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val repaint = object : JComponent() {
            override fun paintComponent(g: Graphics) {
                val graphics = image.createGraphics()
                this@paintToImage.paint(graphics)
                graphics.dispose()
            }
        }
        val host = JFrame()
        try {
            host.contentPane.add(repaint)
            host.setSize(100, 100)
            host.isVisible = true
            repaint.repaint()
            RepaintManager.currentManager(repaint).paintDirtyRegions()
        } finally {
            host.dispose()
        }
        return image
    }
}
