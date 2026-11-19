import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** 一次性工具：把启动图标缩成通知小图标（24dp 档），保留 alpha。 */
public class MakeNotifIcon {
    public static void main(String[] args) throws Exception {
        File src = new File(args[0]);
        BufferedImage in = ImageIO.read(src);
        System.out.println("src " + in.getWidth() + "x" + in.getHeight()
                + " type=" + in.getType()
                + " corner=0x" + Integer.toHexString(in.getRGB(0, 0)));
        // 统计透明像素占比，判断能不能当通知小图标
        long transparent = 0;
        for (int y = 0; y < in.getHeight(); y += 2) {
            for (int x = 0; x < in.getWidth(); x += 2) {
                if ((in.getRGB(x, y) >>> 24) < 16) transparent++;
            }
        }
        long total = (long) (in.getHeight() / 2 + 1) * (in.getWidth() / 2 + 1);
        System.out.println("transparent ratio = " + String.format("%.3f", transparent * 1.0 / total));

        int[] sizes = {48, 72, 96, 144};
        String[] dirs = {"drawable-mdpi", "drawable-hdpi", "drawable-xhdpi", "drawable-xxhdpi"};
        for (int i = 0; i < sizes.length; i++) {
            int px = sizes[i];
            BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(in, 0, 0, px, px, null);
            g.dispose();
            File dir = new File(args[1], dirs[i]);
            dir.mkdirs();
            ImageIO.write(out, "png", new File(dir, "ic_stat_music.png"));
        }
        System.out.println("done");
    }
}
