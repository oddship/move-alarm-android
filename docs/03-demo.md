---
title: Demo
description: Explore the alarm list, seven-minute routine, movement calendar and on-device assistant.
---

# See Move Alarm in action

<link rel="stylesheet" href="../_static/move-alarm.css">

<div class="move-first-alarm">
  <div>
    <h2>Set an alarm</h2>
    <ol>
      <li>Tap <strong>Edit time</strong> and choose the days it should ring.</li>
      <li>Choose push-ups, jumping jacks, or dance, then set a target.</li>
      <li>Try <strong>Practice</strong>, then tap <strong>Save alarm</strong>.</li>
    </ol>
    <p><a href="../setup/">Read the setup guide</a></p>
  </div>
  <a class="move-hero-screen" href="../_static/screenshots/alarm-sheet.webp"><img class="move-screen" src="../_static/screenshots/alarm-sheet.webp" alt="Alarm editor with a large clock, weekday buttons, and a push-up target" width="648" height="1440"></a>
</div>

## A morning with Move Alarm

Tap any screen to enlarge it. These captures use sample alarm and activity data on an Android emulator.

<div class="move-gallery">
  <figure>
    <a href="../_static/screenshots/home.webp"><img class="move-screen" src="../_static/screenshots/home.webp" alt="Alarm list with the next countdown, skip control and setup check" loading="lazy"></a>
    <figcaption><strong>Before bed</strong><br>Check the countdown and last seven days. Use Skip next for a day off.</figcaption>
  </figure>
  <figure>
    <a href="../_static/screenshots/routine.webp"><img class="move-screen" src="../_static/screenshots/routine.webp" alt="Illustrated marching example with camera and timer options" loading="lazy"></a>
    <figcaption><strong>After the challenge</strong><br>Start an optional seven-minute routine. Track reps with the camera or use a timer without habit credit.</figcaption>
  </figure>
  <figure>
    <a href="../_static/screenshots/history.webp"><img class="move-screen" src="../_static/screenshots/history.webp" alt="Amber weekly activity grid showing six consecutive days and details for the selected day" loading="lazy"></a>
    <figcaption><strong>Movement history</strong><br>Tap the seven-day strip on the alarm list to explore a full year. Select a date for details.</figcaption>
  </figure>
  <figure>
    <a href="../_static/screenshots/assistant.webp"><img class="move-screen" src="../_static/screenshots/assistant.webp" alt="Assistant menu with alarm, routine and briefing options" loading="lazy"></a>
    <figcaption><strong>On-device assistant</strong><br>Menu preview with simulated availability. The options appear when Gemini Nano is ready.</figcaption>
  </figure>
</div>

[How activity counts](../setup/#track-a-habit) · [Try the assistant](../setup/#use-the-on-device-assistant)

## Play Mirror match

<div class="move-first-alarm">
  <div>
    <h3>Six poses, one round</h3>
    <p>Open <strong>Camera coach</strong> and copy the figure. Hold the pose for a beat to unlock the next one. Only your shoulders and hands need to fit in the shot.</p>
    <p>Play a shuffled sequence or ask the on-device assistant to mix one. Turn on voice cues to play from across the room.</p>
    <p><a href="../camera/#mirror-match">How to play</a></p>
  </div>
  <a class="move-hero-screen" href="../_static/screenshots/mirror.webp"><img class="move-screen" src="../_static/screenshots/mirror.webp" alt="Mirror match before the camera starts, with an illustrated wings-out target and optional voice coach" loading="lazy"></a>
</div>

## Try the pose overlay

Toggle the joint markers below. Turn on **Pose overlay** in **Practice** to check your own framing.

<fieldset class="move-preview">
  <legend>Exercise illustrations</legend>
  <input type="radio" name="pose-preview" id="pose-on" checked>
  <label for="pose-on">Overlay on</label>
  <input type="radio" name="pose-preview" id="pose-off">
  <label for="pose-off">Overlay off</label>

  <figure class="move-pose-example" id="pose-jumping-jacks">
    <h3>Jumping jacks</h3>
    <div class="move-preview-screens">
      <img src="../_static/pose-jumping-jacks.webp" alt="Front view. Left, feet together and arms down. Right, feet apart and hands overhead." width="900" height="600" loading="lazy">
      <svg class="move-pose-on" viewBox="0 0 770 513" aria-hidden="true" focusable="false">
        <path d="M148 160L139 229L145 286 M240 160L250 229L243 286 M148 160L240 160 M148 160L169 240L173 334L179 440 M240 160L219 240L217 334L211 440 M169 240L219 240 M471 146L444 89L419 42 M573 145L600 87L629 40 M471 146L573 145 M471 146L490 245L451 344L416 448 M573 145L551 245L586 345L624 446 M490 245L551 245"/>
        <circle cx="148" cy="160" r="5"/> <circle cx="139" cy="229" r="5"/> <circle cx="145" cy="286" r="5"/>
        <circle cx="240" cy="160" r="5"/> <circle cx="250" cy="229" r="5"/> <circle cx="243" cy="286" r="5"/>
        <circle cx="169" cy="240" r="5"/> <circle cx="173" cy="334" r="5"/> <circle cx="179" cy="440" r="5"/>
        <circle cx="219" cy="240" r="5"/> <circle cx="217" cy="334" r="5"/> <circle cx="211" cy="440" r="5"/>
        <circle cx="471" cy="146" r="5"/> <circle cx="444" cy="89" r="5"/> <circle cx="419" cy="42" r="5"/>
        <circle cx="573" cy="145" r="5"/> <circle cx="600" cy="87" r="5"/> <circle cx="629" cy="40" r="5"/>
        <circle cx="490" cy="245" r="5"/> <circle cx="451" cy="344" r="5"/> <circle cx="416" cy="448" r="5"/>
        <circle cx="551" cy="245" r="5"/> <circle cx="586" cy="345" r="5"/> <circle cx="624" cy="446" r="5"/>
      </svg>
    </div>
    <figcaption>
      <p class="move-pose-labels"><strong>Arms down, feet together</strong><strong>Hands up, feet apart</strong></p>
      <p>Return to the starting position to count one rep.</p>
    </figcaption>
  </figure>

  <figure class="move-pose-example" id="pose-push-ups">
    <h3>Push-ups</h3>
    <div class="move-preview-screens">
      <img src="../_static/pose-push-ups.webp" alt="Side view. Left, a high plank with straight arms. Right, elbows bent with the chest close to the floor." width="1080" height="360" loading="lazy">
      <svg class="move-pose-on" viewBox="0 0 770 257" aria-hidden="true" focusable="false">
        <path d="M100 101L88 153L79 210 M100 101L181 131L243 158L303 179 M503 158L506 181L487 213 M503 158L574 167L639 175L706 184"/>
        <circle cx="100" cy="101" r="5"/> <circle cx="88" cy="153" r="5"/> <circle cx="79" cy="210" r="5"/>
        <circle cx="181" cy="131" r="5"/> <circle cx="243" cy="158" r="5"/> <circle cx="303" cy="179" r="5"/>
        <circle cx="503" cy="158" r="5"/> <circle cx="506" cy="181" r="5"/> <circle cx="487" cy="213" r="5"/>
        <circle cx="574" cy="167" r="5"/> <circle cx="639" cy="175" r="5"/> <circle cx="706" cy="184" r="5"/>
      </svg>
    </div>
    <figcaption>
      <p class="move-pose-labels"><strong>Top position</strong><strong>Lowered position</strong></p>
      <p>Press back up to finish the rep.</p>
    </figcaption>
  </figure>

  <figure class="move-pose-example" id="pose-push-ups-front">
    <h3>Push-ups facing the camera</h3>
    <div class="move-preview-screens">
      <img src="../_static/pose-push-ups-front.webp" alt="Two head-on push-up positions with both palms visible. Left, arms straight. Right, chest lowered and elbows bent." width="1080" height="450" loading="lazy">
      <svg class="move-pose-on" viewBox="0 0 770 321" aria-hidden="true" focusable="false">
        <path d="M143 114L119 185L108 266 M250 114L276 185L289 266 M143 114L250 114 M480 177L447 176L452 266 M630 177L669 176L659 266 M480 177L630 177"/>
        <circle cx="143" cy="114" r="5"/><circle cx="119" cy="185" r="5"/><circle cx="108" cy="266" r="5"/>
        <circle cx="250" cy="114" r="5"/><circle cx="276" cy="185" r="5"/><circle cx="289" cy="266" r="5"/>
        <circle cx="480" cy="177" r="5"/><circle cx="447" cy="176" r="5"/><circle cx="452" cy="266" r="5"/>
        <circle cx="630" cy="177" r="5"/><circle cx="669" cy="176" r="5"/><circle cx="659" cy="266" r="5"/>
      </svg>
    </div>
    <figcaption>
      <p class="move-pose-labels"><strong>Top position</strong><strong>Lowered position</strong></p>
      <p>Lower your chest and press back up to count a rep.</p>
    </figcaption>
  </figure>

  <figure class="move-pose-example" id="pose-dance">
    <h3>Dance</h3>
    <div class="move-preview-screens">
      <img src="../_static/pose-dance.webp" alt="Two front-facing freestyle dance moves, a side step with one arm out and a step the other way with bent elbows." width="900" height="600" loading="lazy">
      <svg class="move-pose-on" viewBox="0 0 770 513" aria-hidden="true" focusable="false">
        <path d="M102 141L79 187L133 150 M223 136L281 130L351 123 M102 141L223 136 M102 141L116 263L91 356L94 438 M223 136L194 268L246 344L296 432 M116 263L194 268 M480 138L438 181L449 119 M573 141L587 185L609 136 M480 138L573 141 M480 138L489 269L441 332L468 438 M573 141L556 270L609 362L674 441 M489 269L556 270"/>
        <circle cx="102" cy="141" r="5"/> <circle cx="79" cy="187" r="5"/> <circle cx="133" cy="150" r="5"/>
        <circle cx="223" cy="136" r="5"/> <circle cx="281" cy="130" r="5"/> <circle cx="351" cy="123" r="5"/>
        <circle cx="116" cy="263" r="5"/> <circle cx="91" cy="356" r="5"/> <circle cx="94" cy="438" r="5"/>
        <circle cx="194" cy="268" r="5"/> <circle cx="246" cy="344" r="5"/> <circle cx="296" cy="432" r="5"/>
        <circle cx="480" cy="138" r="5"/> <circle cx="438" cy="181" r="5"/> <circle cx="449" cy="119" r="5"/>
        <circle cx="573" cy="141" r="5"/> <circle cx="587" cy="185" r="5"/> <circle cx="609" cy="136" r="5"/>
        <circle cx="489" cy="269" r="5"/> <circle cx="441" cy="332" r="5"/> <circle cx="468" cy="438" r="5"/>
        <circle cx="556" cy="270" r="5"/> <circle cx="609" cy="362" r="5"/> <circle cx="674" cy="441" r="5"/>
      </svg>
    </div>
    <figcaption>
      <p class="move-pose-labels"><strong>Step and reach</strong><strong>Shift and lift</strong></p>
      <p>Try these moves or improvise. Keep moving to run the timer.</p>
    </figcaption>
  </figure>
</fieldset>

[See where to put your phone](../camera/).
