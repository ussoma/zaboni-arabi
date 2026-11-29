import torch, scipy.io.wavfile as w, re, sys
from transformers import VitsModel, AutoTokenizer
m = VitsModel.from_pretrained("facebook/mms-tts-tgk"); t = AutoTokenizer.from_pretrained("facebook/mms-tts-tgk")
vocab = set(t.get_vocab())
for i, line in enumerate(open("ad/lines.txt", encoding="utf-8").read().strip().split("\n"), 1):
    txt = re.sub(r"[«»—\-]", " ", line).lower()
    print(i, "unknown chars:", sorted({c for c in txt if c not in vocab and c != " "}))
    for seed in (1, 2, 3):
        torch.manual_seed(seed)
        m.config.speaking_rate = 0.95
        with torch.no_grad(): out = m(**t(txt, return_tensors="pt")).waveform[0].numpy()
        w.write(f"out/l{i}_s{seed}.wav", m.config.sampling_rate, out)
