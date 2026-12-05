package dev.mimic;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioPlayer;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import org.bukkit.entity.Entity;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Связь с Simple Voice Chat: записывает речь игроков и воспроизводит её «изо рта» мимика.
 */
public final class VoiceBridge implements VoicechatPlugin {

    private final MimicPlugin plugin;
    private final PhraseStore store;
    private volatile VoicechatServerApi api;

    public VoiceBridge(MimicPlugin plugin, PhraseStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    @Override
    public String getPluginId() {
        return "mimic";
    }

    @Override
    public void initialize(VoicechatApi api) {
        if (api instanceof VoicechatServerApi serverApi) {
            this.api = serverApi;
        }
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;
        UUID id = sender.getPlayer().getUuid();
        store.onPacket(id, event.getPacket().getOpusEncodedData(), System.currentTimeMillis());
    }

    public boolean ready() {
        return api != null;
    }

    /** Создаёт «рот» мимика — звуковой канал, привязанный к сущности. */
    public Speaker createSpeaker(Entity entity) {
        VoicechatServerApi a = api;
        if (a == null) return null;
        EntityAudioChannel channel = a.createEntityAudioChannel(UUID.randomUUID(), a.fromEntity(entity));
        if (channel == null) return null;
        return new Speaker(a, channel);
    }

    public static final class Speaker {
        private final VoicechatServerApi api;
        private final EntityAudioChannel channel;
        private volatile AudioPlayer player;

        private Speaker(VoicechatServerApi api, EntityAudioChannel channel) {
            this.api = api;
            this.channel = channel;
        }

        public boolean isPlaying() {
            AudioPlayer p = player;
            return p != null && p.isPlaying();
        }

        public void play(List<byte[]> frames, Settings.VoiceMode mode) {
            if (isPlaying()) return;
            channel.setDistance(mode.distance());
            channel.setWhispering(mode.whisper());

            OpusDecoder decoder = api.createDecoder();
            OpusEncoder encoder = api.createEncoder();
            float gain = mode.gain();
            Iterator<byte[]> it = frames.iterator();

            Supplier<short[]> source = () -> {
                if (!it.hasNext()) return null;
                short[] pcm = decoder.decode(it.next());
                if (gain != 1.0f) {
                    for (int i = 0; i < pcm.length; i++) {
                        int v = Math.round(pcm[i] * gain);
                        pcm[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
                    }
                }
                return pcm;
            };

            AudioPlayer p = api.createAudioPlayer(channel, encoder, source);
            p.setOnStopped(() -> {
                decoder.close();
                encoder.close();
            });
            player = p;
            p.startPlaying();
        }

        public void stop() {
            AudioPlayer p = player;
            if (p != null && p.isPlaying()) p.stopPlaying();
        }
    }
}
