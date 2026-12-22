# 분산 벡터 획 재현 방법

제품 기준 52319c9411e966f5dc19863af8dbaed3dba3c26e. 도구는 앱이나 기본 CI에 포함하지 않는다. 독립 Linux JVM에서 JDK 21, Kotlin 2.1.21 JVM target 17, JUnit 4.13.2, Robolectric 4.14.1 NATIVE, android-all-15-robolectric-12650502(API 35)와 네이티브 그래픽 라이브러리가 필요하다. 이 작업공간에서 /workspace/harness/spreadbase.jar는 해당 제품 코드와 테스트의 컴파일본이고 libs에는 의존성, resources에는 리소스가 있다. 다른 환경에서는 같은 파일을 core/drawing 테스트 소스로 컴파일하고 해당 테스트 클래스 경로와 Robolectric SDK 경로를 사용한다.

```bash
cd /workspace/harness
bash spread.sh
for workload in 20-10000 64-10000 20-100000 64-100000; do
  java -Xmx512m -Dworkload="$workload" -Drobolectric.usePreinstrumentedJars=false \
    -Drobolectric.offline=true -Drobolectric.dependency.dir=libs \
    -cp 'resources:spread.jar:spreadbase.jar:../art/core/drawing/src/test/resources:libs/*' \
    org.junit.runner.JUnitCore com.pashkite.artium.core.drawing.DistributedVectorProbe || break
done
```

spread.sh의 컴파일 명령은 다음과 같다.

```bash
cp=$(echo libs/*.jar | tr ' ' ':')
java -cp '../k/*' org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
  -Xfriend-paths=spreadbase.jar -classpath "spreadbase.jar:$cp" -d spread.jar \
  ../art/tools/raster/DistributedVectorProbe.kt
```

- 단일 조건의 종료 상태와 Linux wait4 최대 RSS(KiB)를 기록하려면 위 Java 실행 대신 `python3 spread.py spreadbase 20-10000` 등을 사용한다. 매번 같은 이름의 로그가 덮어써진다. 중단된 로그와 완주한 로그를 섞지 않는다. 종료 상태 0과 JUnit 성공을 확인한다.
- 4096² 래스터 2층과 나머지 벡터 층에 고정 시드로 짧은 선을 분산하고 10번째마다 경계 부근, 251번째마다 긴 선을 넣는다. 매회 맨 위에 한 획을 추가한다. sample 열은 회차, execute ms, 전체 합성 ms, 전체 재생 층 수, 추가 렌더 층 수, 나머지 적중 층 수, 캐시 보유 픽셀 바이트다. 0은 빈 캐시, 1은 준비, 2~8은 반복 표본이다. 반복 시에도 예산 초과로 재생될 수 있다.
- ops는 합성본을 512² 소프트웨어 Canvas에 이동·확대해 그린 시간, Undo, Redo 순으로 모두 ms다. Compose 입력 지연이나 타일 단독 조회 시간은 측정하지 않는다. Undo/Redo에 재합성은 포함하지 않는다. heap은 반복 직후 JVM 힙 표본 최대, gc는 매회 직전의 명시적 GC를 제외한 획 추가와 합성 구간의 카운터 차이다. crc는 최종 합성 픽셀 비교용이다.
- 비교 시 같은 조건을 새 JVM에서 교차 실행하고 회차 0과 2~8을 나누어 정렬 후 floor((N−1)×p) 위치를 보고한다. 표본이 적은 빈 캐시는 원시값과 횟수를 함께 남긴다. 512 MiB는 JVM 힙 상한이며 네이티브 메모리는 별도다. 100만·1,000만 획에 이 전체 비트맵 도구를 사용하지 않는다.
