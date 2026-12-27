"""Exibe o espectrograma do microfone em tempo real.

Uso local:
    python -m pip install -r requirements-spectrogram.txt
    python live_spectrogram.py

Este utilitario e um validador do sinal. O APK continua capturando o
microfone no proprio Android para evitar latencia e dependencia de rede.
"""

from __future__ import annotations

from queue import Empty, Full, Queue

import matplotlib.pyplot as plt
import numpy as np
import sounddevice as sd
from matplotlib.animation import FuncAnimation
from scipy import signal
from scipy.signal import windows

try:
    from scipy.signal import ShortTimeFFT
except ImportError:  # SciPy 1.10, still compatible with Python 3.8.
    ShortTimeFFT = None


SAMPLE_RATE = 48_000
FFT_SIZE = 2_048
HOP_SIZE = FFT_SIZE // 2
DISPLAY_SECONDS = 8
MAX_FREQUENCY_HZ = 12_000
QUEUE_BLOCKS = 32

audio_queue: Queue[np.ndarray] = Queue(maxsize=QUEUE_BLOCKS)


def audio_callback(
    indata: np.ndarray,
    frames: int,
    time_info: object,
    status: sd.CallbackFlags,
) -> None:
    """Recebe blocos do microfone sem bloquear o callback de audio."""
    if status:
        print(status)
    try:
        audio_queue.put_nowait(indata[:, 0].copy())
    except Full:
        # Se a janela estiver ocupada, descartar o bloco mais antigo mantem o
        # grafico ao vivo em vez de acumular atraso.
        try:
            audio_queue.get_nowait()
            audio_queue.put_nowait(indata[:, 0].copy())
        except (Empty, Full):
            pass


def main() -> None:
    window = windows.hann(FFT_SIZE, sym=False)
    short_time_fft = None
    if ShortTimeFFT is not None:
        short_time_fft = ShortTimeFFT(
            win=window,
            hop=HOP_SIZE,
            fs=SAMPLE_RATE,
            fft_mode="onesided",
            scale_to="magnitude",
        )

    samples = np.zeros(SAMPLE_RATE * DISPLAY_SECONDS, dtype=np.float32)
    frequencies = np.fft.rfftfreq(FFT_SIZE, 1 / SAMPLE_RATE)
    frequency_mask = frequencies <= MAX_FREQUENCY_HZ

    figure, axis = plt.subplots(figsize=(11, 5))
    figure.canvas.manager.set_window_title("BioVision - Espectrograma ao vivo")
    image = axis.imshow(
        np.full((frequency_mask.sum(), 2), -90.0),
        origin="lower",
        aspect="auto",
        interpolation="nearest",
        extent=(0, DISPLAY_SECONDS, 0, MAX_FREQUENCY_HZ),
        vmin=-90,
        vmax=-10,
        cmap="viridis",
    )
    axis.set_title("BioVision - Espectrograma do microfone")
    axis.set_xlabel("Tempo (s)")
    axis.set_ylabel("Frequencia (Hz)")
    figure.colorbar(image, ax=axis, label="Intensidade (dB)")

    def update(_frame: int):
        nonlocal samples

        blocks: list[np.ndarray] = []
        while True:
            try:
                blocks.append(audio_queue.get_nowait())
            except Empty:
                break

        if blocks:
            incoming = np.concatenate(blocks)
            incoming = incoming[-len(samples) :]
            samples = np.roll(samples, -len(incoming))
            samples[-len(incoming) :] = incoming

            if short_time_fft is not None:
                power = short_time_fft.spectrogram(samples)
                current_mask = frequency_mask
            else:
                frequencies, _, power = signal.spectrogram(
                    samples,
                    fs=SAMPLE_RATE,
                    window=window,
                    nperseg=FFT_SIZE,
                    noverlap=FFT_SIZE - HOP_SIZE,
                    nfft=FFT_SIZE,
                    detrend=False,
                    scaling="spectrum",
                    mode="psd",
                )
                current_mask = frequencies <= MAX_FREQUENCY_HZ

            decibels = 10 * np.log10(np.maximum(power[current_mask, :], 1e-10))
            image.set_data(decibels)
            image.set_extent((0, DISPLAY_SECONDS, 0, MAX_FREQUENCY_HZ))

        return (image,)

    animation = FuncAnimation(
        figure,
        update,
        interval=80,
        blit=False,
        cache_frame_data=False,
    )

    try:
        with sd.InputStream(
            samplerate=SAMPLE_RATE,
            channels=1,
            dtype="float32",
            blocksize=HOP_SIZE,
            callback=audio_callback,
        ):
            plt.show()
    except sd.PortAudioError as error:
        raise SystemExit(
            "Nao foi possivel abrir o microfone. Verifique a permissao "
            f"e o dispositivo de entrada: {error}"
        ) from error
    finally:
        # Mantem a referencia viva durante o loop do Matplotlib.
        del animation


if __name__ == "__main__":
    main()
