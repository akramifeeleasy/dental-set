import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * اصلاح نام فایل‌های داخل APK: ویندوز برخی مسیرها را با «\» می‌نویسد؛ اندروید «/» می‌خواهد.
 * روش فشرده‌سازی هر فایل هم حفظ می‌شود؛ چون resources.arsc باید بدون فشرده‌سازی (STORED)
 * بماند، وگرنه اندروید ۱۱ و بالاتر نصب را رد می‌کند.
 */
public class FixZip {
    public static void main(String[] args) throws Exception {
        ZipInputStream in = new ZipInputStream(new FileInputStream(args[0]));
        ZipOutputStream out = new ZipOutputStream(new FileOutputStream(args[1]));
        ZipEntry e;
        while ((e = in.getNextEntry()) != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            byte[] data = bo.toByteArray();
            String name = e.getName().replace('\\', '/');
            ZipEntry n = new ZipEntry(name);
            n.setTime(e.getTime());
            if (e.getMethod() == ZipEntry.STORED) {
                CRC32 crc = new CRC32();
                crc.update(data);
                n.setMethod(ZipEntry.STORED);
                n.setSize(data.length);
                n.setCompressedSize(data.length);
                n.setCrc(crc.getValue());
            } else {
                n.setMethod(ZipEntry.DEFLATED);
            }
            out.putNextEntry(n);
            out.write(data);
            out.closeEntry();
        }
        in.close();
        out.close();
        System.out.println("fixed zip -> " + args[1]);
    }
}
