package sistema_maderera.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

@Service
public class VinculacionTotpService {
    private static final String ALFABETO_BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final Duration VIGENCIA = Duration.ofMinutes(10);
    private final Clock reloj;
    private final SecureRandom aleatorio = new SecureRandom();

    public VinculacionTotpService(Clock reloj) {
        this.reloj = reloj;
    }

    public Preparacion preparar(Long usuarioId) {
        byte[] bytes = new byte[20];
        aleatorio.nextBytes(bytes);
        return new Preparacion(usuarioId, codificarBase32(bytes), reloj.instant().plus(VIGENCIA));
    }

    public boolean vigente(Preparacion preparacion, Long usuarioId) {
        return preparacion.usuarioId().equals(usuarioId) && reloj.instant().isBefore(preparacion.venceEn());
    }

    public OptionalLong pasoValido(String secreto, String codigo, long ultimoPaso) {
        if (codigo == null || !codigo.matches("[0-9]{6}")) {
            return OptionalLong.empty();
        }
        long pasoActual = reloj.instant().getEpochSecond() / 30;
        byte[] esperado = codigo.getBytes(StandardCharsets.US_ASCII);
        byte[] clave = decodificarBase32(secreto);
        for (long paso : new long[] {pasoActual, pasoActual - 1, pasoActual + 1}) {
            if (paso > ultimoPaso && MessageDigest.isEqual(esperado, codigoParaPaso(clave, paso))) {
                return OptionalLong.of(paso);
            }
        }
        return OptionalLong.empty();
    }

    public byte[] generarQr(Preparacion preparacion, String etiqueta) {
        String nombre = UriUtils.encode(etiqueta, StandardCharsets.UTF_8);
        String enlace = "otpauth://totp/MADERPRO:" + nombre + "?secret=" + preparacion.secreto()
                + "&issuer=MADERPRO&algorithm=SHA1&digits=6&period=30";
        try {
            var matriz = new QRCodeWriter().encode(enlace, BarcodeFormat.QR_CODE, 224, 224);
            var imagen = new BufferedImage(matriz.getWidth(), matriz.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < matriz.getHeight(); y++) {
                for (int x = 0; x < matriz.getWidth(); x++) {
                    imagen.setRGB(x, y, matriz.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
                }
            }
            var salida = new ByteArrayOutputStream();
            ImageIO.write(imagen, "png", salida);
            return salida.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("No se pudo generar el QR de verificación.", e);
        }
    }

    private String codificarBase32(byte[] bytes) {
        StringBuilder clave = new StringBuilder(32);
        int acumulado = 0;
        int bitsDisponibles = 0;
        for (byte valor : bytes) {
            acumulado = (acumulado << Byte.SIZE) | Byte.toUnsignedInt(valor);
            bitsDisponibles += Byte.SIZE;
            while (bitsDisponibles >= 5) {
                bitsDisponibles -= 5;
                clave.append(ALFABETO_BASE32.charAt((acumulado >>> bitsDisponibles) & 31));
            }
        }
        return clave.toString();
    }

    private byte[] decodificarBase32(String secreto) {
        byte[] clave = new byte[20];
        int acumulado = 0;
        int bitsDisponibles = 0;
        int indice = 0;
        for (int i = 0; i < secreto.length(); i++) {
            acumulado = (acumulado << 5) | ALFABETO_BASE32.indexOf(secreto.charAt(i));
            bitsDisponibles += 5;
            if (bitsDisponibles >= Byte.SIZE) {
                bitsDisponibles -= Byte.SIZE;
                clave[indice++] = (byte) (acumulado >>> bitsDisponibles);
            }
        }
        return clave;
    }

    private byte[] codigoParaPaso(byte[] clave, long paso) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(clave, "HmacSHA1"));
            byte[] firma = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(paso).array());
            int inicio = firma[firma.length - 1] & 0x0F;
            int numero = ByteBuffer.wrap(firma, inicio, Integer.BYTES).getInt() & Integer.MAX_VALUE;
            return String.format(Locale.ROOT, "%06d", numero % 1_000_000).getBytes(StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo verificar el código temporal.", e);
        }
    }

    public record Preparacion(Long usuarioId, String secreto, Instant venceEn) implements Serializable {}
}
