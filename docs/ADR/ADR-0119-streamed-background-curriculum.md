# ADR-0119: 오프라인 커리큘럼 로딩을 백그라운드·스트림으로 이동

## 배경

Home의 LearningViewModel 초기화는 Main viewModelScope에서 CurriculumLoader.load()를 동기 실행했다. 7개 전체 JSON(18,920,322바이트)을 String으로 변환하고 다시 파싱하므로 화면 스레드에서 큰 일시 할당과 실행 지연이 발생한다. 실제 release tablet 첫 화면 지연(5.489초), skipped frames와 LOS GC를 관측했으나 에뮬레이터 시스템도 지연이 있었다. 이 변경을 기존 ANR의 원인 확정 또는 완치로 보지 않는다.

## 결정

동일 Kotlin serialization Json 설정을 이용하는 InputStream decode로 바꾸고 stream을 use로 닫는다. LearningViewModel은 cold load를 Dispatchers.IO로 이동하는 loadInBackground()를 호출하고, 기존 bundle/cache identity·Room upsert·isLoaded 순서를 유지한다. 다른 호출자의 동기 load는 호환성을 유지하며 Studio LessonGuide는 이미 IO에서 실행한다. 기존 자료 파일·스키마·출력·참고자료 필터·오류 처리 불변. Coroutine 테스트는 실제 isLoaded를 기다린다.

## 검증 (host, Android UI는 별도)

실제 저장소 Kotlin 모델과 CurriculumLoader, 7개 전체 원본 JSON(파일 접근만 host stub)로 Kotlin2.1.21/JDK21 paired 6회: 완전한 BundledCurriculum 동등성 및 cache identity 성공. 원본 cold caller thread 누적 alloc265.7–270.7MB → 스트림106.9–109.4MB(약60% 감소); p50 172.05→150.24ms, 최초 JIT 실행은 593.91→671.55ms로 느려 모든 경우 CPU 시간을 개선했다고 주장하지 않는다. 실제 변경된 suspend API 4회 (동기 원본 대 background) 7개 asset 모두 caller 외 worker에서 접근, 데이터 동등성 및 cache identity 확인. 최초 caller 누적 alloc270.1MB→0.47MB, 후속 cold instance 265.7–265.9MB→296B. 이는 전체 메모리나 실제 Android UI 프레임 시간이 아닌 host thread allocation이며 worker에도 allocation이 발생한다.

Robolectric 전체 stream vs 기존 decode equality/cache regression과 LearningViewModel의 loaded 상태를 기다리는 기존 회귀 검증을 추가했다. 실제 Android CI 및 동일 release tablet 고정 시나리오 비교는 대기. 기존 ANR 병합 hold 유지; S Pen 물리 지연 / 40K 일반 편집기 cap은 별도.
