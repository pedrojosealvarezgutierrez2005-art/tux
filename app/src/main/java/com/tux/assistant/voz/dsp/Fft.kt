package com.tux.assistant.voz.dsp

/** Transformada de Fourier rápida (radix 2). Sin dependencias, corre en la CPU del teléfono. */
object Fft {

    fun transformar(re: FloatArray, im: FloatArray) {
        val n = re.size
        require(im.size == n)
        require(Integer.bitCount(n) == 1) { "El tamaño debe ser potencia de dos." }

        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }

        var len = 2
        while (len <= n) {
            val ang = -2.0 * Math.PI / len
            val wr = Math.cos(ang).toFloat()
            val wi = Math.sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var curR = 1f
                var curI = 0f
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val br = re[b] * curR - im[b] * curI
                    val bi = re[b] * curI + im[b] * curR
                    re[b] = re[a] - br
                    im[b] = im[a] - bi
                    re[a] += br
                    im[a] += bi
                    val nR = curR * wr - curI * wi
                    curI = curR * wi + curI * wr
                    curR = nR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
