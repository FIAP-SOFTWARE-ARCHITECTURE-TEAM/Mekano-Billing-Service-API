package com.fiap.mekano.billing.rest.qrcode;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

@ApplicationScoped
public class QrCodePngGenerator {

    public byte[] gerar(String conteudo, int tamanho) {
        if (conteudo == null || conteudo.isBlank()) {
            throw new IllegalArgumentException("conteúdo do QR Code é obrigatório");
        }
        try {
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.CHARACTER_SET, "UTF-8",
                    EncodeHintType.MARGIN, 1,
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            BitMatrix matriz = new QRCodeWriter()
                    .encode(conteudo, BarcodeFormat.QR_CODE, tamanho, tamanho, hints);
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matriz, "PNG", saida);
            return saida.toByteArray();
        } catch (WriterException | IOException exception) {
            throw new IllegalStateException("não foi possível gerar a imagem do QR Code", exception);
        }
    }
}
