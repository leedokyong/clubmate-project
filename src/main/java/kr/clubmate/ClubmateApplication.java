package kr.clubmate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ClubmateApplication {

	public static void main(String[] args) {
		SpringApplication.run(ClubmateApplication.class, args);
	}

}
