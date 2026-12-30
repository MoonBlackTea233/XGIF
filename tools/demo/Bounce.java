import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import java.nio.file.*;

/**
 * Original silent loop. From the repository root run with JDK 17 and FFmpeg:
 * java tools/demo/Bounce.java [ffmpeg-executable] [output.mp4]
 */
public class Bounce {
    static final double TAU = Math.PI * 2;
    static final Color INK = new Color(0x27214A);
    static final int W = 384, H = 216, SCALE = 3;

    static void dot(Graphics2D g, double x, double y, double rx, double ry) {
        g.fill(new Ellipse2D.Double(x-rx, y-ry, rx*2, ry*2));
    }

    static void star(Graphics2D g, double x, double y, double r) {
        Path2D s = new Path2D.Double();
        s.moveTo(x, y-r);
        s.quadTo(x,y,x+r,y);
        s.quadTo(x,y,x,y+r);
        s.quadTo(x,y,x-r,y);
        s.quadTo(x,y,x,y-r);
        g.fill(s);
    }

    static void ball(Graphics2D scene, double x, double floor, double r, double height,
                     int color, double beat) {
        Graphics2D g = (Graphics2D) scene.create();
        double t = beat - Math.floor(beat);
        double lift = 4*t*(1-t);
        double distance = Math.min(t, 1-t);
        double squash = Math.exp(-distance*distance*490);
        double sy = 1 + .13*(1-lift) - .37*squash;
        double w = r*(1.25+.3*lift);
        g.translate(x + 7*Math.sin(TAU*t), floor);
        g.setPaint(new RadialGradientPaint(0,0,1,new float[]{0,1},
                new Color[]{new Color(24,14,81,(int)(185-100*lift)),new Color(24,14,81,0)}));
        g.scale(w, 8);
        dot(g,0,0,1,1);
        g.scale(1/w, 1.0/8);
        g.translate(0,-sy*r-height*lift);
        g.scale(1/sy,sy);
        g.rotate(.18*Math.sin(TAU*t));
        g.setColor(INK);
        dot(g,0,0,r,r);
        g.setColor(new Color(color));
        dot(g,0,0,r-2,r-2);
        g.setColor(new Color(255,255,255,175));
        dot(g,-r*.39,-r*.56,r*.18,r*.09);
        g.setColor(INK);
        for(int i : new int[]{-1, 1}) dot(g, i*r*.34, -1, 1.9, 3.4-2.4*squash);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(-4,4,0,10,4,4));
        g.dispose();
    }

    static void draw(BufferedImage frame, double time) {
        Graphics2D g = frame.createGraphics();
        g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0,0,new Color(0x8479F5),0,145,new Color(0xFFCEB9)));
        g.fillRect(0,0,W,H);
        g.setColor(new Color(0xFFDB83));
        dot(g,306,60 + 3*Math.cos(time*TAU),35,35);
        g.setColor(new Color(255,255,255,220));
        for (int i=0; i<5; i++)
            star(g, 24+81*i, 35+16*Math.cos(i*2), 6+3*Math.sin(i+time*TAU));
        double shift = 8*Math.sin(TAU*time);
        dot(g,92+shift,46,37,6);
        dot(g,84+shift,41,16,12);
        dot(g,105+shift,43,11,9);
        g.setColor(new Color(0x7970DB));
        g.fillPolygon(new int[]{0,58,120,191,248,338,384,384,0},
                new int[]{118,78,131,85,121,77,127,205,205},9);
        g.setColor(new Color(0x4434AB));
        g.fillPolygon(new int[]{0,46,126,201,267,322,384,384,0},
                new int[]{92,133,98,145,93,136,101,210,210},9);
        g.setColor(new Color(0x312580));
        dot(g,192,218,315,72);
        g.setColor(new Color(0x6253DC));
        dot(g,192,224,262,66);
        ball(g,91,178,22,77,0xFFA965,time*3+.18);
        ball(g,293,178,22,77,0x80F1E9,time*3+.80);
        ball(g,192,192,31,118,0xDCFF78,time*2+.48);
        g.dispose();
    }

    public static void main(String[] args) throws Exception {
        Path path = Path.of(args.length > 1 ? args[1] : "app/src/lab/res/raw/loop.mp4");
        Files.createDirectories(path.toAbsolutePath().getParent());
        Process p = new ProcessBuilder(args.length > 0 ? args[0] : "ffmpeg",
                "-loglevel","error","-y","-f","rawvideo","-pix_fmt","bgr24","-s",
                W*SCALE+"x"+H*SCALE,"-r","24","-i","pipe:0","-an",
                "-vf","scale=384:216:flags=lanczos","-pix_fmt","yuv420p","-c:v","libx264",
                "-profile:v","baseline","-crf","19","-g","12","-sc_threshold","0",
                "-movflags","+faststart",path.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        BufferedImage frame = new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_3BYTE_BGR);
        try (OutputStream out = p.getOutputStream()) {
            for(int i = 0; i < 60; i++) {
                draw(frame,i/60.0);
                out.write(((DataBufferByte)frame.getRaster().getDataBuffer()).getData());
            }
        }
        if (p.waitFor()!=0) throw new IOException("FFmpeg failed");
    }
}
