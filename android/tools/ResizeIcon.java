import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** ساخت آیکون‌های launcher در اندازه‌های مختلف از تصویر مبدأ. */
public class ResizeIcon {
    public static void main(String[] args) throws Exception {
        File src = new File(args[0]);
        File res = new File(args[1]);
        BufferedImage img = ImageIO.read(src);
        String[][] sizes = {
                {"mdpi", "48"}, {"hdpi", "72"}, {"xhdpi", "96"}, {"xxhdpi", "144"}, {"xxxhdpi", "192"}
        };
        for (String[] s : sizes) {
            int n = Integer.parseInt(s[1]);
            File dir = new File(res, "mipmap-" + s[0]);
            dir.mkdirs();
            BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = out.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,
                    java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img.getScaledInstance(n, n, Image.SCALE_SMOOTH), 0, 0, null);
            g.dispose();
            ImageIO.write(out, "png", new File(dir, "ic_launcher.png"));
            ImageIO.write(out, "png", new File(dir, "ic_launcher_bg.png"));
            System.out.println("wrote " + dir + " (" + n + "px)");
        }
    }
}
