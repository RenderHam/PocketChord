# HiChord Functional & Architectural Specification

A complete functional breakdown of the HiChord pocket chord synthesizer—covering its physical/virtual controls, harmony engine, sound synthesis, effects, performance modes, looper, and built-in utilities—designed as a blueprint for building an equivalent software application.

---

## 1. Core Interface & Control Components

### A. Primary Input Controls
* **7 Diatonic Chord Triggers (Keys 1–7):** Represent the seven scale degrees (I, ii, iii, IV, V, vi, vii°) of the currently selected musical key and scale.
* **8-Way Directional Joystick + Center Click:**
  * **8 Directional Vectors (N, NE, E, SE, S, SW, W, NW):** Apply real-time harmonic voicings and chord quality transformations while held. Releasing snaps the chord back to its base diatonic state.
  * **Joystick Click (Center Press):** Multi-context action button used for Looper transport (Record / Overdub / Play / Stop / Clear), Chord Lock confirmation, and menu selection.
* **3 Navigation & Modifier Buttons:** Used to access menus, shift octaves, change keys, cycle inversions, and switch performance modes.
* **Master Volume Control:** Rotary scroll wheel / slider controlling master output gain (and individual track levels when held in combination with Chord Keys 1–7 in Mixer mode).

### B. Display & Feedback Interface
* **Primary Status Readout:** Displays active chord name (e.g., `Cmaj7`, `Emin/C`), inversion state, lock status indicator (small circle/icon), current Key, Scale, Octave offset, and BPM.
* **Parameter Menu View:** Displays active mode, waveform/engine selection, effect parameter values, and looper track states (recording, playing, muted, empty).

### C. Audio & MIDI I/O Routing
* **Audio Output:** Stereo output stream with automatic internal speaker mute behavior when external line/headphones are connected.
* **Audio Input (Microphone / Line In):** Feeds the live Vocoder, Chromatic Tuner, and User Sampler.
* **MIDI I/O:** Bidirectional class-compliant MIDI over USB and TRS MIDI Out (transmitting chord note arrays, control changes, and clock sync).

---

## 2. Harmony & Chord Engine

### A. Diatonic Mapping & Scale Management
* **Key Selection:** 12 chromatic root notes (`C` through `B`). Changing the key transposes all 7 triggers while preserving their intervallic relationships.
* **Scale Selection:** Supports Major, Natural Minor, Harmonic Minor, Melodic Minor, Dorian, Phrygian, Lydian, Mixolydian, and Locrian scales.
* **Nashville Number System Layout:** Triggers 1–7 automatically map to the triads built on each degree of the active scale.

### B. Real-Time Joystick Voicing Modes
The joystick supports **5 selectable voicing banks** that dictate what the 8 directions output:
1. **Default Mode:** Standard extensions and quality swaps:
   * **Up (N):** Major / Minor quality flip
   * **Up-Right (NE):** Dominant 7th (`7`)
   * **Right (E):** Major 7th (`maj7`) / Minor 7th (`m7`)
   * **Down-Right (SE):** 9th (`9` / `add9`)
   * **Down (S):** Suspended 4th (`sus4`)
   * **Down-Left (SW):** 6th (`6`)
   * **Left (W):** Diminished (`dim`)
   * **Up-Left (NW):** Augmented (`aug`)
2. **Extended Mode:** Upper-structure jazz voicings (9ths, 11ths, 13ths, altered dominants).
3. **Chromatic Mode:** Parallel chromatic shifts and half-step passing chords.
4. **Borrow Mode:** Modal interchange chords borrowed from parallel major/minor modes (e.g., `bVI`, `bVII`, `iv`).
5. **OG Mode:** Classic original firmware triad/seventh mapping.

### C. Chord Modifiers & Articulation
* **Chord Lock:** Holding a Chord Key + Joystick Direction + clicking/confirming locks that voicing onto that specific key. Locked chords remain pinned until unlocked or until the scale is changed.
* **Slash Chords (Polychord Bass):** Holding Chord Key A (bass note) while pressing Chord Key B (upper chord) outputs `Chord B / Root A` (e.g., pressing 1 then 3 plays `Em/C`). Active across Play, Strum, Drone, Arp, and Repeat modes.
* **Manual Inversions:** Holding a Chord Key and tapping the Inversion modifier cycles through Root Position, 1st Inversion, 2nd Inversion, and 3rd Inversion.
* **Smart Voice Leading (`V. LEAD`):** Toggleable algorithm that automatically selects the inversion with the smallest pitch distance (minimal voice movement) from the previously played chord.

---

## 3. Sound Generation & Synthesis Engine

### A. Polyphony & Oscillator Architecture
* **Voice Allocation:** 6-note polyphony with 2 oscillators per voice (12 oscillators total), plus dedicated sub-bass and drum voices.
* **Sound Engines / Waveforms:**
  * **Subtractive / Analog:** Sawtooth, Square, Triangle, Sine.
  * **Electric Piano / Keys:** Wurlitzer (`Wurli`), FM Electric Piano (`Piano`).
  * **FM Synthesis:** Multi-operator frequency modulation patches.
  * **Sample Playback:** User-loaded WAV samples pitched across the chord notes.
  * **Hybrid Engine:** Layered synth oscillator + sample transient.
* **Sub-Bass Generator (`BASS`):** Automatically extracts the root note (or lowest slash-chord bass note) and generates a dedicated sub-octave oscillator underneath the harmony.
* **Voicing Spread (`STEREO` / `VOICES`):** Controls unison detuning, voice stacking, and stereo panning width across individual chord tones.

### B. Envelope & Modulation
* **ADSR Envelope Presets:** 6 curated envelope curves (`TOUCH`, `PLUCK`, `SWELL`, `LONG`, `SHORT`, `SUSTAIN`) controlling Attack, Decay, Sustain, and Release times.
* **LFO:** Periodic pitch/filter modulation with selectable intensity rates (`OFF`, `LOW`, `MED`, `HIGH`).
* **Glide (Portamento):** Smooth pitch slewing between chord transitions (`ON` / `OFF`).

---

## 4. Audio Effects Chain

* **Filter:** Resonant Low-Pass Filter with real-time cutoff control.
* **Reverb (`VERB`):** Spatial room/hall reverberation toggle and depth presets.
* **Delay:** Tempo-synced (BPM-locked) stereo echo with feedback control.
* **Chorus:** Dual-delay pitch modulation for thickening synth voices.
* **Flanger:** Short swept comb-filtering effect.
* **Tremolo:** Rhythmic amplitude modulation synced to internal clock/LFO.
* **Drive:** Soft-clipping saturation and harmonic warmth.

---

## 5. Performance & Play Modes (14 Modes)

1. **Play:** Standard polyphonic chord trigger; all notes of the chord sound simultaneously on key press.
2. **Strum:** Staggers note-on events across the chord voicing (upward or downward) to simulate guitar/harp strumming.
3. **Lead:** Monophonic melody mode; maps the 7 keys to single scale notes with octave/joystick pitch bending.
4. **Drone:** Latches the active chord infinitely until another chord is triggered or stopped; joystick movements morph the sustained harmony continuously.
5. **Arpeggiator (`ARP`):** Steps through the notes of the held chord in rhythmic patterns synced to BPM (supports custom step patterns and pattern randomization).
6. **Repeat:** Rhythmic chord-chopping/retriggering mode synced to clock subdivisions.
7. **Sequencer:** Multi-step programmable chord and note sequencer tied to BPM.
8. **Drums:** Maps the 7 keys to individual percussion hits (Kick, Snare, Closed Hat, Open Hat, Clap, Tom, Perc) across selectable drum kits.
9. **Drum Loops:** Triggers pre-programmed, tempo-synced rhythmic backing patterns across multiple genres/kits.
10. **Auto-Drum:** Generates dynamic drum fills and pattern variations in real time based on joystick position.
11. **Vocoder:** Uses live microphone/audio input to modulate the carrier synth chords played via the 7 keys.
12. **Sampler:** Captures live audio from the mic/input and maps it chromatically across the chord engine.
13. **Chord Hiro (Rhythm Game):** Interactive falling-note rhythm mini-game using the 7 chord keys and joystick voicings.
14. **Ear Trainer:** Aural training utility that plays mystery diatonic chords or joystick qualities and prompts the user to identify and match them by ear.

---

## 6. Multi-Track Looper & Mixer

### A. Looper Architecture
* **6 Audio/Loop Tracks + 1 Metronome Track (7 Channels Total):**
  * Tracks 1–6 record quantized, tempo-locked loops of any mode (Chords, Bass, Lead, Drums, Vocoder).
  * Track 7 serves as the dedicated click/metronome channel.
* **Transport State Machine:**
  * **Empty -> Recording:** First press arms/starts recording on the selected track.
  * **Recording -> Playing:** Second press closes the loop (quantized to bar length) and begins seamless playback.
  * **Playing -> Overdubbing:** Subsequent press layers additional audio onto the active track.
  * **Undo / Clear:** Hold action clears individual tracks or wipes the entire session.

### B. Track Mixer
* **Mute/Unmute Matrix:** Keys 1–6 toggle mute states for Tracks 1–6; Key 7 toggles the Metronome.
* **Per-Track Gain Staging:** Holding a Track Key (1–7) while adjusting the Volume control sets that individual track's relative mix volume.

---

## 7. Built-In Utilities, Presets & Generators

* **Chromatic Tuner:** Uses the onboard microphone/input to detect incoming pitch frequency and display cent-offset tuning accuracy.
* **Global Tempo & Tap Tempo (`BPM`):** Master clock governing Arpeggiator, Repeat, Sequencer, Drum Loops, Delay, and Looper quantization.
* **Randomizers:**
  * **Random Sound:** Randomizes oscillator waveform, ADSR, filter, and effects chain.
  * **Random Pattern:** Generates new arpeggiator or sequencer step patterns.
  * **Random All:** Generates a completely new patch, scale, and rhythmic setup simultaneously.
* **Preset Slots (`P1–P4`):** Stores and recalls complete snapshots including Key, Scale, Chord Locks, Sound Engine parameters, Effects states, and Joystick mode.
* **Companion App Integration:** External data interface for importing custom WAV samples, editing custom step-arpeggio grids, configuring hybrid synth layers, and generating patches from text prompts.
